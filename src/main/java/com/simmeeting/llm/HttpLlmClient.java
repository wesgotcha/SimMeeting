package com.simmeeting.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.simmeeting.exception.LlmException;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;
import com.simmeeting.util.JsonUtil;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * OpenAI 兼容 HTTP API 实现（默认 DeepSeek：POST {baseUrl}/chat/completions）。
 * 超时默认 30 秒，可重试错误重试 1 次；不记录 API Key 与请求正文。
 */
public class HttpLlmClient implements LlmClient {
    public static final String ENGINE_NAME = "DeepSeek";
    private static final int MAX_CONTINUATIONS = 2;
    private static final String CONTINUE_PROMPT =
            "请紧接你上一段发言的中断处继续输出剩余内容。直接从下一个字开始写，不要重复已经输出的部分，"
                    + "不要加角色名前缀、解释、标题或 Markdown。";

    private record ParsedResponse(String content, String finishReason) {
    }

    private final String endpoint;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutSeconds;
    private final int maxTokens;
    private final double temperature;
    private final boolean disableThinking;
    private final long retryDelayMs;
    private final HttpClient httpClient;

    public HttpLlmClient(String baseUrl, String apiKey, String model, int timeoutSeconds,
                         int maxTokens, double temperature, boolean disableThinking, long retryDelayMs) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.endpoint = buildEndpoint(this.baseUrl);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null ? "" : model.trim();
        this.timeoutSeconds = timeoutSeconds;
        this.maxTokens = maxTokens;
        this.temperature = temperature;
        this.disableThinking = disableThinking;
        this.retryDelayMs = Math.max(0, retryDelayMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    public static String buildEndpoint(String baseUrl) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        if (base.endsWith("/chat/completions")) {
            return base;
        }
        return base + "/chat/completions";
    }

    @Override
    public LlmReply complete(LlmRequest request) throws LlmException {
        if (apiKey.isEmpty()) {
            throw new LlmException(LlmException.Kind.CONFIG, "未配置 API Key",
                    "LLM 鉴权配置缺失：未填写 deepseek.apiKey。请在 config.properties 中填写 DeepSeek API Key（或设置环境变量 DEEPSEEK_API_KEY），或将 llm.provider 设为 mock 使用离线模式。");
        }
        if (model.isEmpty()) {
            throw new LlmException(LlmException.Kind.CONFIG, "未配置模型名",
                    "LLM 模型配置缺失：deepseek.model 为空。请填写 deepseek-flash（或 deepseek-chat）后重启，或将 llm.provider 设为 mock。");
        }
        String body = buildRequestBody(request);
        LlmException last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                HttpResponse<String> response = send(body);
                ParsedResponse parsed = parseResponse(response);
                String raw = parsed.content();
                int continuations = 0;
                while ("length".equalsIgnoreCase(parsed.finishReason())
                        && raw.length() < OutputGuard.MAX_LENGTH
                        && continuations < MAX_CONTINUATIONS) {
                    try {
                        HttpResponse<String> next = send(buildContinuationBody(request, raw));
                        ParsedResponse continued = parseResponse(next);
                        if (continued.content().isEmpty()) {
                            break;
                        }
                        raw = raw + continued.content();
                        parsed = continued;
                        continuations++;
                    } catch (LlmException continuationError) {
                        // 续写失败时保留已拿到的前半段，不让整条回复丢失
                        break;
                    }
                }
                String cleaned = OutputGuard.clean(raw, request.aiRole());
                if (cleaned.isEmpty()) {
                    throw new LlmException(LlmException.Kind.BAD_RESPONSE, "返回内容为空或触发了安全拦截",
                            "LLM 返回了空内容或疑似泄露提示词的内容（已触发安全拦截），本次发言未采用。请重试一次；若反复出现，可临时使用 Mock 离线模式。");
                }
                return new LlmReply(cleaned, ENGINE_NAME, false, null);
            } catch (LlmException e) {
                last = e;
                if (!isRetryable(e.getKind()) || attempt == 2) {
                    throw e;
                }
                sleepBeforeRetry(e.getKind() == LlmException.Kind.RATE_LIMIT
                        || e.getKind() == LlmException.Kind.SERVER ? retryDelayMs * 2 : retryDelayMs);
            }
        }
        throw last == null ? new LlmException(LlmException.Kind.NETWORK, "未知网络错误",
                "LLM 请求失败且没有返回结果。请检查网络与配置后重试，或将 llm.provider 设为 mock。") : last;
    }

    private static boolean isRetryable(LlmException.Kind kind) {
        return kind == LlmException.Kind.TIMEOUT
                || kind == LlmException.Kind.NETWORK
                || kind == LlmException.Kind.RATE_LIMIT
                || kind == LlmException.Kind.SERVER
                || kind == LlmException.Kind.BAD_RESPONSE;
    }

    private void sleepBeforeRetry(long delayMs) throws LlmException {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException(LlmException.Kind.NETWORK, "重试等待被中断",
                    "LLM 重试等待被中断。请重新发送一次发言；如仍失败，可切换到 Mock 模式。", e);
        }
    }

    private String buildRequestBody(LlmRequest request) {
        JsonObject root = baseRequestBody();
        JsonArray messages = new JsonArray();
        messages.add(message("system", PromptBuilder.buildSystem(request)));
        messages.add(message("user", PromptBuilder.buildUser(request)));
        root.add("messages", messages);
        return JsonUtil.COMPACT.toJson(root);
    }

    private String buildContinuationBody(LlmRequest request, String partialRaw) {
        JsonObject root = baseRequestBody();
        JsonArray messages = new JsonArray();
        messages.add(message("system", PromptBuilder.buildSystem(request)));
        messages.add(message("user", PromptBuilder.buildUser(request)));
        messages.add(message("assistant", partialRaw));
        messages.add(message("user", CONTINUE_PROMPT));
        root.add("messages", messages);
        return JsonUtil.COMPACT.toJson(root);
    }

    private JsonObject baseRequestBody() {
        JsonObject root = new JsonObject();
        root.addProperty("model", model);
        root.addProperty("stream", false);
        root.addProperty("temperature", temperature);
        root.addProperty("max_tokens", maxTokens);
        if (disableThinking) {
            JsonObject thinking = new JsonObject();
            thinking.addProperty("type", "disabled");
            root.add("thinking", thinking);
        }
        return root;
    }

    private static JsonObject message(String role, String content) {
        JsonObject msg = new JsonObject();
        msg.addProperty("role", role);
        msg.addProperty("content", content);
        return msg;
    }

    private HttpResponse<String> send(String body) throws LlmException {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new LlmException(LlmException.Kind.CONFIG, "baseUrl 格式错误",
                    "LLM 服务地址格式不正确：" + baseUrl + "。请检查 config.properties 中的 deepseek.baseUrl（默认 https://api.deepseek.com）。", e);
        }
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new LlmException(LlmException.Kind.TIMEOUT, "请求超时（" + timeoutSeconds + " 秒）",
                    "LLM 请求超时（超过 " + timeoutSeconds + " 秒未返回）。请检查网络连接后重试；若持续超时，可把 llm.provider 设为 mock 离线演示。", e);
        } catch (ConnectException e) {
            throw new LlmException(LlmException.Kind.NETWORK, "无法连接服务器",
                    "无法连接 LLM 服务（" + baseUrl + "）：网络不可用、代理异常或服务地址有误。请检查网络与 deepseek.baseUrl 配置；也可临时切换 llm.provider=mock。", e);
        } catch (IOException e) {
            throw new LlmException(LlmException.Kind.NETWORK, "网络异常（" + e.getClass().getSimpleName() + "）",
                    "LLM 网络请求失败：" + safeShort(e.getMessage()) + "。请检查网络连接、防火墙或代理后重试；也可以先使用 Mock 离线模式继续会议。", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException(LlmException.Kind.NETWORK, "请求被中断",
                    "LLM 请求被中断。请重新发送一次发言；若仍失败，可切换到 Mock 离线模式。", e);
        }
    }

    private ParsedResponse parseResponse(HttpResponse<String> response) throws LlmException {
        int status = response.statusCode();
        String body = response.body() == null ? "" : response.body();
        if (status != 200) {
            throw mapHttpError(status, body);
        }
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                throw new JsonParseException("choices 为空");
            }
            JsonObject choice = choices.get(0).getAsJsonObject();
            JsonObject message = choice.getAsJsonObject("message");
            if (message == null || !message.has("content") || message.get("content").isJsonNull()) {
                throw new JsonParseException("message.content 为空");
            }
            JsonElement finishReason = choice.get("finish_reason");
            String reason = finishReason == null || finishReason.isJsonNull() ? "" : finishReason.getAsString();
            return new ParsedResponse(message.get("content").getAsString(), reason);
        } catch (RuntimeException e) {
            throw new LlmException(LlmException.Kind.BAD_RESPONSE, "响应 JSON 无法解析",
                    "LLM 返回的数据格式异常（不是有效的 OpenAI 兼容响应）。请确认 deepseek.baseUrl 指向 /chat/completions 兼容接口，或暂时使用 Mock 离线模式。", e);
        }
    }

    private LlmException mapHttpError(int status, String body) {
        String apiMessage = extractApiMessage(body);
        if (status == 401 || status == 403) {
            return new LlmException(LlmException.Kind.UNAUTHORIZED, "鉴权失败（HTTP " + status + "）",
                    "LLM 鉴权失败（HTTP " + status + "）：API Key 无效、已过期或没有该模型权限。请检查 config.properties 中的 deepseek.apiKey（或环境变量 DEEPSEEK_API_KEY）以及 deepseek.model 后重启程序。");
        }
        if (status == 429) {
            return new LlmException(LlmException.Kind.RATE_LIMIT, "请求限流或余额不足（HTTP 429）",
                    "LLM 请求过于频繁或账户额度不足（HTTP 429）。请稍等片刻再试并检查 DeepSeek 账户余额；也可把 llm.provider 设为 mock 离线演示。");
        }
        if (status == 400 || status == 404 || status == 422) {
            return new LlmException(LlmException.Kind.REQUEST, "请求被拒绝（HTTP " + status + "）",
                    "LLM 拒绝了请求（HTTP " + status + "）：" + (apiMessage.isEmpty() ? "参数或模型名不受支持" : apiMessage)
                            + "。请检查 deepseek.model（当前为 " + model + "，推荐 deepseek-flash）与 deepseek.baseUrl，或将 llm.provider 设为 mock。");
        }
        if (status >= 500) {
            return new LlmException(LlmException.Kind.SERVER, "服务端错误（HTTP " + status + "）",
                    "LLM 服务暂时不可用（HTTP " + status + "）。请稍后重试；若配置了 fallbackToMock=true，程序会自动降级到 Mock 离线模式继续会议。");
        }
        return new LlmException(LlmException.Kind.SERVER, "异常状态码（HTTP " + status + "）",
                "LLM 返回了未预期的状态码 HTTP " + status + "。请检查服务地址和账户状态后重试，或切换到 Mock 离线模式。");
    }

    private static String extractApiMessage(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonElement error = root.get("error");
            if (error != null && error.isJsonObject()) {
                JsonElement msg = error.getAsJsonObject().get("message");
                if (msg != null && !msg.isJsonNull()) {
                    return truncate(msg.getAsString(), 120);
                }
            }
            JsonElement msg = root.get("message");
            if (msg != null && !msg.isJsonNull()) {
                return truncate(msg.getAsString(), 120);
            }
        } catch (RuntimeException ignored) {
            // 非 JSON 错误页，不直接展示原始内容
        }
        return "";
    }

    private static String safeShort(String message) {
        if (message == null || message.isBlank()) {
            return "未知网络错误";
        }
        return truncate(message.replaceAll("\\s+", " "), 100);
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    @Override
    public String engineName() {
        return ENGINE_NAME;
    }
}
