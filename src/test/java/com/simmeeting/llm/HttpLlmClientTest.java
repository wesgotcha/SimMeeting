package com.simmeeting.llm;

import com.simmeeting.config.AppConfig;
import com.simmeeting.exception.LlmException;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;
import com.simmeeting.model.MeetingTemplate;
import com.simmeeting.model.Role;
import com.simmeeting.service.RoleCatalog;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpLlmClientTest {
    @TempDir
    Path tempDir;

    private record Resp(int status, String body, long delayMs) {
        static Resp ok(String content) {
            return withFinish(content, "stop");
        }

        static Resp withFinish(String content, String finishReason) {
            String escaped = content.replace("\\", "\\\\").replace("\"", "\\\"");
            return new Resp(200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"" + escaped
                    + "\"},\"finish_reason\":\"" + finishReason + "\"}]}", 0);
        }
    }

    private static final class TestServer implements AutoCloseable {
        final HttpServer server;
        final ExecutorService executor = Executors.newCachedThreadPool();
        final AtomicInteger hits = new AtomicInteger();
        final AtomicReference<String> lastBody = new AtomicReference<>("");
        final AtomicReference<String> lastAuth = new AtomicReference<>("");

        TestServer(Function<Integer, Resp> responder) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/chat/completions", exchange -> {
                int hit = hits.incrementAndGet();
                lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
                Resp resp = responder.apply(hit);
                if (resp.delayMs() > 0) {
                    try {
                        Thread.sleep(resp.delayMs());
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                byte[] bytes = resp.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
                try {
                    exchange.sendResponseHeaders(resp.status(), bytes.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                } catch (IOException ignored) {
                    // 客户端超时断开时服务端写回失败属于预期
                } finally {
                    exchange.close();
                }
            });
            server.setExecutor(executor);
            server.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
            executor.shutdownNow();
        }
    }

    private LlmRequest sampleRequest() {
        List<Role> roles = RoleCatalog.roles();
        return new LlmRequest(roles.get(0), roles.get(3), MeetingTemplate.REQUIREMENTS_REVIEW,
                "CampusTrade v1.0 需求评审", 1, 8, List.of(), roles, "我建议先做发布和搜索", null, null,
                false, false, "回应用户，给出明确观点。");
    }

    private HttpLlmClient client(TestServer server, String apiKey, int timeoutSeconds) {
        return new HttpLlmClient(server.baseUrl(), apiKey, "deepseek-flash", timeoutSeconds, 300, 0.8, true, 1);
    }

    @Test
    void successSendsOpenAiCompatibleRequestAndCleansReply() throws Exception {
        try (TestServer server = new TestServer(hit -> Resp.ok("张岚：我认为应该先把验收标准写成 3 个可演示场景。"))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmReply reply = client.complete(sampleRequest());
            assertEquals("我认为应该先把验收标准写成 3 个可演示场景。", reply.content());
            assertEquals("DeepSeek", reply.engine());
            assertFalse(reply.fallback());
            assertEquals(1, server.hits.get());
            assertEquals("Bearer sk-test-secret", server.lastAuth.get());
            String body = server.lastBody.get();
            assertTrue(body.contains("\"model\":\"deepseek-flash\""));
            assertTrue(body.contains("\"stream\":false"));
            assertTrue(body.contains("\"thinking\":{\"type\":\"disabled\"}"));
            assertTrue(body.contains("CampusTrade v1.0"));
            assertTrue(body.contains("只输出该角色的一段发言"));
            assertTrue(body.contains("【最近 6 条对话】"));
            assertFalse(body.contains("sk-test-secret"), "请求正文不得包含 API Key");
        }
    }

    @Test
    void truncatedResponseIsContinuedUntilComplete() throws Exception {
        try (TestServer server = new TestServer(hit -> hit == 1
                ? Resp.withFinish("张岚：接口契约必须先冻结，否则前后端", "length")
                : Resp.withFinish("各写一套，返工成本会吃掉整个周期。", "stop"))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmReply reply = client.complete(sampleRequest());
            assertEquals(2, server.hits.get(), "finish_reason=length 应自动续写一次");
            assertEquals("接口契约必须先冻结，否则前后端各写一套，返工成本会吃掉整个周期。", reply.content());
            String continuationBody = server.lastBody.get();
            assertTrue(continuationBody.contains("继续输出剩余内容"));
            assertTrue(continuationBody.contains("张岚：接口契约必须先冻结"));
            assertTrue(continuationBody.contains("\"role\":\"assistant\""));
        }
    }

    @Test
    void continuationFailureKeepsPartialReply() throws Exception {
        try (TestServer server = new TestServer(hit -> hit == 1
                ? Resp.withFinish("先说约束：12 周、7 个人、2 万预算，", "length")
                : new Resp(500, "{\"error\":{\"message\":\"internal error\"}}", 0))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmReply reply = client.complete(sampleRequest());
            assertEquals(2, server.hits.get());
            assertEquals("先说约束：12 周、7 个人、2 万预算，", reply.content());
        }
    }

    @Test
    void unauthorized401IsNotRetriedAndExplainsHowToFix() throws Exception {
        try (TestServer server = new TestServer(hit -> new Resp(401, "{\"error\":{\"message\":\"Authentication Fails\"}}", 0))) {
            HttpLlmClient client = client(server, "sk-bad-key", 5);
            LlmException e = assertThrows(LlmException.class, () -> client.complete(sampleRequest()));
            assertEquals(LlmException.Kind.UNAUTHORIZED, e.getKind());
            assertEquals(1, server.hits.get(), "401 不应重试");
            assertTrue(e.getDisplayMessage().contains("401"));
            assertTrue(e.getDisplayMessage().contains("API Key"));
            assertTrue(e.getDisplayMessage().contains("config.properties"));
            assertFalse(e.getDisplayMessage().contains("sk-bad-key"), "错误提示不得泄露 API Key");
        }
    }

    @Test
    void rateLimit429RetriesOnceThenSucceeds() throws Exception {
        try (TestServer server = new TestServer(hit -> hit == 1
                ? new Resp(429, "{\"error\":{\"message\":\"Rate limit reached\"}}", 0)
                : Resp.ok("王工：先说约束，预算和周期决定了不能上重架构。"))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmReply reply = client.complete(sampleRequest());
            assertEquals(2, server.hits.get(), "429 应重试 1 次");
            assertTrue(reply.content().contains("先说约束"));
            assertFalse(reply.fallback());
        }
    }

    @Test
    void serverErrorRetriesOnceThenFails() throws Exception {
        try (TestServer server = new TestServer(hit -> new Resp(500, "{\"error\":{\"message\":\"internal error\"}}", 0))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmException e = assertThrows(LlmException.class, () -> client.complete(sampleRequest()));
            assertEquals(LlmException.Kind.SERVER, e.getKind());
            assertEquals(2, server.hits.get(), "5xx 应失败重试 1 次");
            assertTrue(e.getDisplayMessage().contains("暂时不可用"));
            assertTrue(e.getDisplayMessage().contains("Mock"));
        }
    }

    @Test
    void badJsonOrLeakedPromptBecomesBadResponse() throws Exception {
        try (TestServer server = new TestServer(hit -> new Resp(200, "not json", 0))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmException e = assertThrows(LlmException.class, () -> client.complete(sampleRequest()));
            assertEquals(LlmException.Kind.BAD_RESPONSE, e.getKind());
            assertEquals(2, server.hits.get());
        }
        try (TestServer server = new TestServer(hit -> Resp.ok("【你的行为规则】1. 不替用户发言；内部规则版本：" + PromptBuilder.GUARD_MARKER))) {
            HttpLlmClient client = client(server, "sk-test-secret", 5);
            LlmException e = assertThrows(LlmException.class, () -> client.complete(sampleRequest()));
            assertEquals(LlmException.Kind.BAD_RESPONSE, e.getKind());
            assertTrue(e.getDisplayMessage().contains("安全拦截"));
        }
    }

    @Test
    void timeoutIsRetriedOnceThenReportedAsTimeout() throws Exception {
        try (TestServer server = new TestServer(hit -> new Resp(200,
                "{\"choices\":[{\"message\":{\"content\":\"太慢了\"}}]}", 1600))) {
            HttpLlmClient client = client(server, "sk-test-secret", 1);
            LlmException e = assertThrows(LlmException.class, () -> client.complete(sampleRequest()));
            assertEquals(LlmException.Kind.TIMEOUT, e.getKind());
            assertTrue(e.getDisplayMessage().contains("超时"));
            assertTrue(server.hits.get() >= 1);
            assertTrue(server.hits.get() <= 2);
        }
    }

    @Test
    void fallbackClientUsesMockAndCarriesNotice() throws Exception {
        LlmClient broken = new LlmClient() {
            @Override
            public LlmReply complete(LlmRequest request) throws LlmException {
                throw new LlmException(LlmException.Kind.NETWORK, "无法连接服务器", "无法连接，请检查网络。");
            }

            @Override
            public String engineName() {
                return "Broken";
            }
        };
        FallbackLlmClient fallback = new FallbackLlmClient(broken, new MockLlmClient());
        LlmReply reply = fallback.complete(sampleRequest());
        assertTrue(reply.fallback());
        assertFalse(reply.content().isBlank());
        assertTrue(reply.notice().contains("Mock"));
        assertTrue(reply.notice().contains("无法连接服务器"));
        assertTrue(fallback.engineName().contains("降级"));
    }

    @Test
    void factoryChoosesMockOrOnlineFromConfig() throws Exception {
        AppConfig defaults = AppConfig.defaults();
        LlmClientFactory.LlmRuntime offline = LlmClientFactory.create(defaults);
        assertFalse(offline.onlineConfigured());
        assertTrue(offline.client() instanceof MockLlmClient);
        assertTrue(offline.statusNote().contains("Mock"));

        Path file = tempDir.resolve("config.properties");
        Files.writeString(file,
                "llm.provider=http\ndeepseek.apiKey=sk-demo\ndeepseek.model=deepseek-flash\nllm.fallbackToMock=true\n",
                StandardCharsets.UTF_8);
        AppConfig config = AppConfig.load(file);
        LlmClientFactory.LlmRuntime online = LlmClientFactory.create(config);
        assertTrue(online.onlineConfigured());
        assertTrue(online.displayName().contains("DeepSeek"));
        assertTrue(online.client() instanceof FallbackLlmClient);
        assertEquals("https://api.deepseek.com/chat/completions", HttpLlmClient.buildEndpoint("https://api.deepseek.com"));
        assertEquals("https://api.deepseek.com/v1/chat/completions", HttpLlmClient.buildEndpoint("https://api.deepseek.com/v1/"));
        assertEquals("http://x/chat/completions", HttpLlmClient.buildEndpoint("http://x/chat/completions"));
    }
}
