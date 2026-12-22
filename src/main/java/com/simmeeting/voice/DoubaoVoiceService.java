package com.simmeeting.voice;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.simmeeting.config.AppConfig;
import com.simmeeting.exception.VoiceException;
import com.simmeeting.model.Role;
import com.simmeeting.util.JsonUtil;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 豆包（火山引擎）云端语音实现：
 * - 流式 ASR：新版 Realtime 纯 JSON（默认）或旧版 SAUC 二进制协议（可配置）；
 * - TTS：新版 TTS 2.0 HTTP Chunked（默认，X-Api-Key + seed-tts-2.0）、新版 TTS 3.0 单向流式 HTTP
 *   （可配置）或旧版 HTTP 非流式 V1（AppID + Access Token）。
 * 任何失败都转化为带操作建议的 VoiceException，由界面退回文字继续会议。
 */
public class DoubaoVoiceService implements VoiceService {
    private static final int TTS_TIMEOUT_SECONDS = 30;
    private static final int SAMPLE_RATE = PcmAudio.SAMPLE_RATE;

    private final AppConfig config;
    private final HttpClient httpClient;
    private final AudioPlayer audioPlayer = new AudioPlayer();
    private final AtomicInteger counter = new AtomicInteger();
    private volatile VoiceInputSession currentInput;

    public DoubaoVoiceService(AppConfig config) {
        this.config = config;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    @Override
    public String providerName() {
        String asr = "sauc".equals(config.asrMode()) ? "SAUC 流式 ASR" : "实时 ASR";
        String mode = config.ttsMode();
        String tts = "v1".equals(mode) ? "TTS V1" : "v3".equals(mode) ? "TTS 3.0" : "TTS 2.0";
        return "豆包语音（" + asr + " + " + tts + "）";
    }

    @Override
    public boolean isCloud() {
        return true;
    }

    @Override
    public VoiceInputSession startInput(Consumer<String> partialListener) throws VoiceException {
        VoiceInputSession previous = currentInput;
        if (previous != null) {
            previous.cancel();
            currentInput = null;
        }
        VoiceInputSession session;
        if ("sauc".equals(config.asrMode())) {
            session = new DoubaoSaucAsrSession(config, partialListener).start();
        } else {
            session = new DoubaoRealtimeAsrSession(config, partialListener).start();
        }
        currentInput = session;
        return session;
    }

    @Override
    public void speak(String text, Role role, Runnable onPlaybackStart) throws VoiceException {
        if (text == null || text.isBlank()) {
            throw new VoiceException("语音合成文本为空，无法播报。请继续以文字方式查看回复。");
        }
        if (role == null) {
            throw new VoiceException("语音合成缺少角色信息。请重新选择角色后再试，或继续使用文字发言。");
        }
        String mode = config.ttsMode();
        String voiceId = config.voiceIdFor(role, mode);
        if (voiceId == null || voiceId.isBlank()) {
            throw new VoiceException("角色 " + role.getShortLabel() + " 未配置音色 ID。请在 config.properties 中设置 doubao.voice."
                    + role.getId() + "（可参考 config.example.properties），本次已改为文字显示，可继续会议。");
        }
        byte[] pcm = "v1".equals(mode) ? synthesizeV1(text, voiceId)
                : "v3".equals(mode) ? synthesizeV3(text, voiceId) : synthesizeV2(text, voiceId);
        audioPlayer.playPcm(pcm, SAMPLE_RATE, onPlaybackStart);
    }

    // ---------------------------------------------------------------------
    // TTS 2.0 HTTP Chunked 单向流式（X-Api-Key + X-Api-Resource-Id: seed-tts-2.0）
    // ---------------------------------------------------------------------

    private byte[] synthesizeV2(String text, String voiceId) throws VoiceException {
        if (!config.hasDoubaoV2TtsAuth()) {
            throw new VoiceException("未配置豆包 TTS 2.0 凭据：请在 config.properties 填写 doubao.apiKey（新版控制台获取），"
                    + "或把 doubao.tts.mode 改为 v1 并填写 doubao.appId 与 doubao.accessToken；本次已改为文字显示，可继续会议。");
        }
        String body = buildV2Body(text, voiceId);
        String endpoint = config.ttsV2Url();
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(TTS_TIMEOUT_SECONDS))
                    .header("X-Api-Key", config.doubaoApiKey())
                    .header("X-Api-Resource-Id", config.ttsV2ResourceId())
                    .header("X-Api-Request-Id", UUID.randomUUID().toString())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new VoiceException("豆包 TTS 2.0 地址无效：" + endpoint
                    + "。请检查 config.properties 中的 doubao.tts.v2Url；本次已改为文字显示，可继续会议。", e);
        }

        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException e) {
            throw new VoiceException("豆包语音合成超时（" + TTS_TIMEOUT_SECONDS
                    + " 秒）。请检查网络后重试；本次已改为文字显示，可继续会议。", e);
        } catch (IOException e) {
            throw new VoiceException("无法连接豆包 TTS 2.0 服务（" + endpoint + "）：" + shortMessage(e)
                    + "。请检查网络、代理与防火墙；本次已改为文字显示，可继续会议。", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoiceException("豆包语音合成被中断。请重新发送发言或继续使用文字会议。", e);
        }

        int status = response.statusCode();
        if (status != 200) {
            String errorBody = readLimited(response.body(), 4096);
            throw ttsHttpError("TTS 2.0", status, errorBody, voiceId);
        }

        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                JsonObject event;
                try {
                    event = JsonParser.parseString(trimmed).getAsJsonObject();
                } catch (RuntimeException e) {
                    continue;
                }
                JsonObject codeHolder = event.has("header") && event.get("header").isJsonObject()
                        ? event.getAsJsonObject("header") : event;
                int code = -1;
                if (codeHolder.has("code") && codeHolder.get("code").isJsonPrimitive()) {
                    try {
                        code = codeHolder.get("code").getAsInt();
                    } catch (RuntimeException ignored) {
                        code = -1;
                    }
                }
                String message = stringValue(codeHolder, "message");
                if (code != 0 && code != 20000000) {
                    throw new VoiceException("豆包语音合成失败（code=" + code + "）："
                            + (message.isEmpty() ? "未知错误" : message) + "。" + v2CodeHint(code, message)
                            + "本次已改为文字显示，可继续会议。");
                }
                String data = stringValue(event, "data");
                if (!data.isEmpty()) {
                    try {
                        pcm.write(Base64.getDecoder().decode(data));
                    } catch (IllegalArgumentException e) {
                        throw new VoiceException("豆包语音合成返回了无法解码的音频数据。请重试一次；若仍失败，将保留文字回复继续会议。", e);
                    }
                }
            }
        } catch (IOException e) {
            throw new VoiceException("读取豆包语音合成音频流失败：" + shortMessage(e)
                    + "。请检查网络后重试；本次已改为文字显示，可继续会议。", e);
        }
        if (pcm.size() == 0) {
            throw new VoiceException("豆包语音合成未返回音频数据。请确认音色 ID（" + voiceId
                    + "）为已开通的 TTS 2.0 音色（*_uranus_bigtts），且当前 API Key 所属项目已开通“语音合成 2.0”并有剩余额度；"
                    + "本次已改为文字显示，可继续会议。");
        }
        return pcm.toByteArray();
    }

    private static String buildV2Body(String text, String voiceId) {
        JsonObject reqParams = new JsonObject();
        reqParams.addProperty("text", text);
        reqParams.addProperty("speaker", voiceId);
        JsonObject audioParams = new JsonObject();
        audioParams.addProperty("format", "pcm");
        audioParams.addProperty("sample_rate", SAMPLE_RATE);
        reqParams.add("audio_params", audioParams);
        JsonObject root = new JsonObject();
        root.add("req_params", reqParams);
        return JsonUtil.COMPACT.toJson(root);
    }

    private static String v2CodeHint(int code, String message) {
        String msg = message == null ? "" : message.toLowerCase();
        if (msg.contains("mismatched") || msg.contains("speaker")) {
            return "音色 ID 与 TTS 2.0 资源不匹配，请检查 doubao.voice.* 是否使用 *_uranus_bigtts 的 2.0 音色；";
        }
        if (msg.contains("not granted") || msg.contains("resource")) {
            return "请确认已为当前 API Key 所属项目开通“语音合成 2.0”，且 doubao.tts.v2ResourceId 为 seed-tts-2.0；";
        }
        if (msg.contains("quota") || msg.contains("limit") || code == 429) {
            return "请检查火山引擎账户剩余字数/并发额度，稍后重试；";
        }
        return "请检查 doubao.apiKey、音色 ID 与“语音合成 2.0”开通状态；";
    }

    // ---------------------------------------------------------------------
    // TTS 3.0 单向流式 HTTP
    // ---------------------------------------------------------------------

    private byte[] synthesizeV3(String text, String voiceId) throws VoiceException {
        if (!config.hasDoubaoV3TtsAuth()) {
            throw new VoiceException("未配置豆包 TTS 3.0 凭据：请在 config.properties 填写 doubao.apiKey（新版控制台获取），"
                    + "或把 doubao.tts.mode 改为 v1 并填写 doubao.appId 与 doubao.accessToken；本次已改为文字显示，可继续会议。");
        }
        String endpoint = trimTrailingSlash(config.ttsV3BaseUrl()) + "/api/v3/text-to-speech/"
                + encodePathSegment(voiceId) + "/streaming";
        JsonObject root = new JsonObject();
        root.addProperty("text", text);
        root.addProperty("model_id", config.ttsModelId());
        root.addProperty("enable_subtitle", false);
        JsonObject output = new JsonObject();
        output.addProperty("format", "pcm");
        output.addProperty("sample_rate", SAMPLE_RATE);
        root.add("output_format", output);
        JsonObject voiceSettings = new JsonObject();
        voiceSettings.addProperty("speed", 1.0);
        voiceSettings.addProperty("fidelity_boost", false);
        root.add("voice_settings", voiceSettings);
        String body = JsonUtil.COMPACT.toJson(root);

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(TTS_TIMEOUT_SECONDS))
                    .header("X-Api-Key", config.doubaoApiKey())
                    .header("Content-Type", "application/json")
                    .header("X-Request-Id", UUID.randomUUID().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new VoiceException("豆包 TTS 3.0 地址或音色 ID 无效：" + endpoint
                    + "。请检查 doubao.tts.v3BaseUrl 与 doubao.voice." + roleIdSuffix(voiceId) + " 配置；本次已改为文字显示。", e);
        }

        HttpResponse<InputStream> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException e) {
            throw new VoiceException("豆包语音合成超时（" + TTS_TIMEOUT_SECONDS
                    + " 秒）。请检查网络后重试；本次已改为文字显示，可继续会议。", e);
        } catch (IOException e) {
            throw new VoiceException("无法连接豆包语音合成服务（" + config.ttsV3BaseUrl() + "）：" + shortMessage(e)
                    + "。请检查网络、代理与防火墙；本次已改为文字显示，可继续会议。", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoiceException("豆包语音合成被中断。请重新发送发言或继续使用文字会议。", e);
        }

        int status = response.statusCode();
        if (status != 200) {
            String errorBody = readLimited(response.body(), 4096);
            throw ttsHttpError("TTS 3.0", status, errorBody, voiceId);
        }

        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                JsonObject event;
                try {
                    event = JsonParser.parseString(trimmed).getAsJsonObject();
                } catch (RuntimeException e) {
                    continue;
                }
                String eventType = stringValue(event, "event");
                if ("audio".equals(eventType)) {
                    String audio = stringValue(event, "audio");
                    if (!audio.isEmpty()) {
                        try {
                            pcm.write(Base64.getDecoder().decode(audio));
                        } catch (IllegalArgumentException e) {
                            throw new VoiceException("豆包语音合成返回了无法解码的音频数据。请重试一次；若仍失败，将保留文字回复继续会议。", e);
                        }
                    }
                } else if ("error".equals(eventType)) {
                    String code = stringValue(event, "code");
                    String message = stringValue(event, "message");
                    throw new VoiceException("豆包语音合成返回错误" + (code.isEmpty() ? "" : "（" + code + "）") + "："
                            + (message.isEmpty() ? "未知错误" : message) + "。请检查音色 ID（" + voiceId
                            + "）是否已开通、doubao.apiKey 是否有效；本次已改为文字显示，可继续会议。");
                } else if ("final".equals(eventType)) {
                    break;
                }
            }
        } catch (IOException e) {
            throw new VoiceException("读取豆包语音合成音频流失败：" + shortMessage(e)
                    + "。请检查网络后重试；本次已改为文字显示，可继续会议。", e);
        }
        if (pcm.size() == 0) {
            throw new VoiceException("豆包语音合成未返回音频数据。请确认音色 ID（" + voiceId
                    + "）为已开通的 TTS 3.0 音色且账户额度充足；本次已改为文字显示，可继续会议。");
        }
        return pcm.toByteArray();
    }

    // ---------------------------------------------------------------------
    // TTS V1 HTTP 非流式
    // ---------------------------------------------------------------------

    private byte[] synthesizeV1(String text, String voiceId) throws VoiceException {
        if (!config.hasDoubaoV1TtsAuth()) {
            throw new VoiceException("未配置豆包 TTS V1 凭据：请在 config.properties 填写 doubao.appId 与 doubao.accessToken（旧版控制台），"
                    + "或将 doubao.tts.mode 改为 v3 并填写 doubao.apiKey；本次已改为文字显示，可继续会议。");
        }
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        for (String chunk : splitForV1(text, 240)) {
            byte[] pcm = synthesizeV1Chunk(chunk, voiceId);
            all.write(pcm, 0, pcm.length);
        }
        return all.toByteArray();
    }

    private byte[] synthesizeV1Chunk(String text, String voiceId) throws VoiceException {
        JsonObject root = new JsonObject();
        JsonObject app = new JsonObject();
        app.addProperty("appid", config.doubaoAppId());
        app.addProperty("token", config.doubaoAccessToken());
        app.addProperty("cluster", config.ttsCluster());
        root.add("app", app);
        JsonObject user = new JsonObject();
        user.addProperty("uid", "simmeeting");
        root.add("user", user);
        JsonObject audio = new JsonObject();
        audio.addProperty("voice_type", voiceId);
        audio.addProperty("encoding", "pcm");
        audio.addProperty("rate", SAMPLE_RATE);
        audio.addProperty("speed_ratio", 1.0);
        root.add("audio", audio);
        JsonObject req = new JsonObject();
        req.addProperty("reqid", UUID.randomUUID().toString());
        req.addProperty("text", text);
        req.addProperty("operation", "query");
        root.add("request", req);
        String body = JsonUtil.COMPACT.toJson(root);

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(config.ttsV1Url()))
                    .timeout(Duration.ofSeconds(TTS_TIMEOUT_SECONDS))
                    .header("Authorization", "Bearer;" + config.doubaoAccessToken())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new VoiceException("豆包 TTS V1 地址无效：" + config.ttsV1Url()
                    + "。请检查 config.properties 中的 doubao.tts.v1Url；本次已改为文字显示，可继续会议。", e);
        }
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new VoiceException("豆包语音合成超时（" + TTS_TIMEOUT_SECONDS
                    + " 秒）。请检查网络后重试；本次已改为文字显示，可继续会议。", e);
        } catch (IOException e) {
            throw new VoiceException("无法连接豆包 TTS V1 服务：" + shortMessage(e)
                    + "。请检查网络与代理；本次已改为文字显示，可继续会议。", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoiceException("豆包语音合成被中断。请重新发送发言或继续使用文字会议。", e);
        }
        int status = response.statusCode();
        String responseBody = response.body() == null ? "" : response.body();
        if (status != 200) {
            throw ttsHttpError("TTS V1", status, responseBody, voiceId);
        }
        try {
            JsonObject json = JsonParser.parseString(responseBody).getAsJsonObject();
            int code = json.has("code") && json.get("code").isJsonPrimitive() ? json.get("code").getAsInt() : -1;
            if (code != 3000) {
                String message = stringValue(json, "message");
                String hint = v1CodeHint(code, message);
                throw new VoiceException("豆包语音合成失败（code=" + code + "）："
                        + (message.isEmpty() ? "未知错误" : message) + "。" + hint
                        + "本次已改为文字显示，可继续会议。");
            }
            String data = stringValue(json, "data");
            if (data.isEmpty()) {
                throw new VoiceException("豆包语音合成返回的数据为空。请检查音色 ID（" + voiceId
                        + "）与账户额度后重试；本次已改为文字显示，可继续会议。");
            }
            return Base64.getDecoder().decode(data);
        } catch (VoiceException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new VoiceException("豆包语音合成响应解析失败：" + shortMessage(e)
                    + "。请确认 doubao.tts.v1Url 指向 TTS V1 接口；本次已改为文字显示，可继续会议。", e);
        }
    }

    private static String v1CodeHint(int code, String message) {
        String msg = message == null ? "" : message.toLowerCase();
        if (msg.contains("quota") || msg.contains("concurrency")) {
            return "请检查火山引擎账户额度与并发配额，稍后重试或升级套餐；";
        }
        if (msg.contains("authenticate") || msg.contains("grant") || msg.contains("access denied")) {
            return "请检查 doubao.appId、doubao.accessToken 以及该音色的开通/授权状态；";
        }
        if (code == 3050) {
            return "音色不存在，请检查 doubao.voice.* 中的 voice_type 是否与控制台一致；";
        }
        if (code == 3011 || code == 3010) {
            return "文本为空、过长或语种不匹配，请缩短回复文本后重试；";
        }
        return "请稍后重试，并检查音色开通状态与账户额度；";
    }

    private static List<String> splitForV1(String text, int maxChars) {
        List<String> chunks = new ArrayList<>();
        String remaining = text == null ? "" : text.trim();
        while (remaining.length() > maxChars) {
            int cut = maxChars;
            for (int i = maxChars; i >= Math.max(1, maxChars / 2); i--) {
                char c = remaining.charAt(i - 1);
                if ("。！？；!?;，,、".indexOf(c) >= 0) {
                    cut = i;
                    break;
                }
            }
            chunks.add(remaining.substring(0, cut));
            remaining = remaining.substring(cut).trim();
        }
        if (!remaining.isEmpty()) {
            chunks.add(remaining);
        }
        return chunks;
    }

    private VoiceException ttsHttpError(String stage, int status, String body, String voiceId) {
        String apiMessage = extractApiErrorMessage(body);
        String detail = apiMessage.isEmpty() ? "" : "：" + apiMessage;
        if (status == 401 || status == 403) {
            return new VoiceException("豆包语音合成鉴权失败（HTTP " + status + "）：API Key 或 Access Token 无效、没有该音色权限"
                    + detail + "。请检查 doubao 凭据与音色 ID（" + voiceId + "）是否已开通；也可将 voice.provider 设为 file 继续文字会议。");
        }
        if (status == 429 || status == 3003 || status == 3005) {
            return new VoiceException("豆包语音合成被限流或额度不足（HTTP " + status + detail
                    + "）。请检查火山引擎账户余额/并发额度，稍后重试；本次已改为文字显示，可继续会议。");
        }
        if (status == 404) {
            return new VoiceException("豆包语音合成接口或音色不存在（HTTP 404" + detail + "）。请检查 doubao.tts.v2Url / v3BaseUrl / v1Url 与音色 ID（"
                    + voiceId + "）；本次已改为文字显示，可继续会议。");
        }
        if (status == 400 || status == 422) {
            return new VoiceException("豆包语音合成请求被拒绝（HTTP " + status + detail
                    + "）。请检查音色 ID（" + voiceId + "）与文本内容；本次已改为文字显示，可继续会议。");
        }
        if (status >= 500) {
            return new VoiceException("豆包语音合成服务暂时不可用（HTTP " + status + detail
                    + "）。请稍后重试；本次已改为文字显示，可继续会议。");
        }
        return new VoiceException("豆包语音合成返回未预期状态码 HTTP " + status + detail
                + "。请检查语音配置与账户状态；本次已改为文字显示，可继续会议。");
    }

    private static String extractApiErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            if (root.has("header") && root.get("header").isJsonObject()) {
                String headerMessage = stringValue(root.getAsJsonObject("header"), "message");
                if (!headerMessage.isEmpty()) {
                    return truncate(headerMessage, 140);
                }
            }
            for (String key : List.of("error", "message", "Message")) {
                JsonElement element = root.get(key);
                if (element == null || element.isJsonNull()) {
                    continue;
                }
                if (element.isJsonObject()) {
                    String message = stringValue(element.getAsJsonObject(), "message");
                    if (!message.isEmpty()) {
                        return truncate(message, 140);
                    }
                } else if (element.isJsonPrimitive()) {
                    return truncate(element.getAsString(), 140);
                }
            }
        } catch (RuntimeException ignored) {
            // 非 JSON 错误页面不直接展示
        }
        return "";
    }

    private static String readLimited(InputStream stream, int maxBytes) {
        if (stream == null) {
            return "";
        }
        try (InputStream in = stream) {
            byte[] data = in.readNBytes(maxBytes);
            return new String(data, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static String stringValue(JsonObject object, String key) {
        if (object == null) {
            return "";
        }
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() || !element.isJsonPrimitive() ? "" : element.getAsString();
    }

    private static String trimTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String encodePathSegment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String roleIdSuffix(String voiceId) {
        return "R01..R07（当前音色 " + voiceId + "）";
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static String shortMessage(Throwable cause) {
        String message = cause == null ? null : cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause == null ? "未知错误" : cause.getClass().getSimpleName();
        }
        return truncate(message.replaceAll("\\s+", " ").trim(), 100);
    }

    @Override
    public boolean isSpeaking() {
        return audioPlayer.isSpeaking();
    }

    @Override
    public void stopPlayback() {
        audioPlayer.stopPlayback();
    }

    @Override
    public void close() {
        VoiceInputSession input = currentInput;
        currentInput = null;
        if (input != null) {
            input.cancel();
        }
        audioPlayer.close();
    }
}
