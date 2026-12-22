package com.simmeeting.voice;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;
import com.simmeeting.exception.VoiceException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用本地 HTTP 服务验证 TTS 2.0（seed-tts-2.0，HTTP Chunked JSONL）的请求格式、音频拼接与错误提示。
 */
class DoubaoTtsV2Test {
    @TempDir
    Path tempDir;

    @Test
    void v2RequestCarriesApiKeyResourceAndSpeakerAndConcatenatesAudioChunks() throws Exception {
        byte[] part1 = {1, 2, 3};
        byte[] part2 = {4, 5};
        String body = "{\"code\":0,\"message\":\"\",\"data\":\"" + Base64.getEncoder().encodeToString(part1) + "\"}\n"
                + "{\"code\":0,\"message\":\"\",\"data\":\"" + Base64.getEncoder().encodeToString(part2) + "\"}\n"
                + "{\"code\":20000000,\"message\":\"OK\",\"data\":null}\n";
        AtomicReference<String> seenKey = new AtomicReference<>();
        AtomicReference<String> seenResource = new AtomicReference<>();
        AtomicReference<String> seenBody = new AtomicReference<>();
        withServer(200, body, exchange -> {
            seenKey.set(exchange.getRequestHeaders().getFirst("X-Api-Key"));
            seenResource.set(exchange.getRequestHeaders().getFirst("X-Api-Resource-Id"));
            seenBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        }, url -> {
            DoubaoVoiceService service = new DoubaoVoiceService(configFor(url));
            try {
                byte[] pcm = (byte[]) invokeSynthesizeV2(service, "你好", "zh_female_cancan_uranus_bigtts");
                assertArrayEquals(new byte[]{1, 2, 3, 4, 5}, pcm);
            } finally {
                service.close();
            }
        });
        assertEquals("test-doubao-key", seenKey.get());
        assertEquals("seed-tts-2.0", seenResource.get());
        assertTrue(seenBody.get().contains("\"speaker\":\"zh_female_cancan_uranus_bigtts\""));
        assertTrue(seenBody.get().contains("\"format\":\"pcm\""));
        assertTrue(seenBody.get().contains("\"sample_rate\":16000"));
    }

    @Test
    void v2ErrorCodeInStreamProducesActionableVoiceException() throws Exception {
        String body = "{\"header\":{\"reqid\":\"x\",\"code\":55000000,"
                + "\"message\":\"resource ID is mismatched with speaker related resource\"}}\n";
        withServer(200, body, exchange -> exchange.getRequestBody().readAllBytes(), url -> {
            DoubaoVoiceService service = new DoubaoVoiceService(configFor(url));
            try {
                InvocationTargetException ex = assertThrows(InvocationTargetException.class,
                        () -> invokeSynthesizeV2(service, "你好", "bad_voice"));
                assertTrue(ex.getCause() instanceof VoiceException);
                String message = ((VoiceException) ex.getCause()).getDisplayMessage();
                assertTrue(message.contains("55000000"), message);
                assertTrue(message.contains("音色 ID 与 TTS 2.0 资源不匹配"), message);
            } finally {
                service.close();
            }
        });
    }

    @Test
    void v2Http403HeaderErrorIsExtractedIntoAuthMessage() throws Exception {
        String body = "{\"header\":{\"reqid\":\"x\",\"code\":45000030,"
                + "\"message\":\"[resource_id=volc.seedtts3.default] requested resource not granted\"}}";
        withServer(403, body, exchange -> exchange.getRequestBody().readAllBytes(), url -> {
            DoubaoVoiceService service = new DoubaoVoiceService(configFor(url));
            try {
                InvocationTargetException ex = assertThrows(InvocationTargetException.class,
                        () -> invokeSynthesizeV2(service, "你好", "zh_female_cancan_uranus_bigtts"));
                String message = ((VoiceException) ex.getCause()).getDisplayMessage();
                assertTrue(message.contains("HTTP 403"), message);
                assertTrue(message.contains("requested resource not granted"), message);
            } finally {
                service.close();
            }
        });
    }

    private AppConfig configFor(String url) throws IOException {
        Path file = tempDir.resolve("config-v2.properties");
        Files.writeString(file, "doubao.apiKey=test-doubao-key\n"
                + "voice.provider=doubao\n"
                + "doubao.asr.mode=realtime\n"
                + "doubao.tts.mode=v2\n"
                + "doubao.tts.v2Url=" + url + "\n", StandardCharsets.UTF_8);
        AppConfig config = AppConfig.load(file);
        assertEquals("v2", config.ttsMode());
        return config;
    }

    private static Object invokeSynthesizeV2(DoubaoVoiceService service, String text, String voiceId) throws Exception {
        Method method = DoubaoVoiceService.class.getDeclaredMethod("synthesizeV2", String.class, String.class);
        method.setAccessible(true);
        try {
            return method.invoke(service, text, voiceId);
        } catch (InvocationTargetException e) {
            throw e;
        }
    }

    private interface ServerCheck {
        void accept(HttpExchange exchange) throws IOException;
    }

    private interface UrlConsumer {
        void accept(String url) throws Exception;
    }

    private static void withServer(int status, String responseBody, ServerCheck check, UrlConsumer test) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/tts", exchange -> {
            check.accept(exchange);
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            test.accept("http://127.0.0.1:" + server.getAddress().getPort() + "/tts");
        } finally {
            server.stop(0);
        }
    }
}
