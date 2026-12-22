package com.simmeeting.voice;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.simmeeting.config.AppConfig;
import com.simmeeting.exception.VoiceException;
import com.simmeeting.util.JsonUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 豆包大模型流式语音识别旧版/SAUC 二进制协议：wss://openspeech.bytedance.com/api/v3/sauc/bigmodel。
 * 支持旧控制台 AppID + Access Token（X-Api-App-Key / X-Api-Access-Key）与新版 X-Api-Key 两种鉴权。
 */
final class DoubaoSaucAsrSession implements VoiceInputSession, WebSocket.Listener {
    private final AppConfig config;
    private final Consumer<String> onPartial;
    private final HttpClient httpClient;
    private final Object lock = new Object();
    private final Object sendLock = new Object();
    private final ByteArrayOutputStream binaryAccumulator = new ByteArrayOutputStream();
    private final AtomicInteger sequence = new AtomicInteger(1);
    private final boolean useSequence;

    private volatile WebSocket webSocket;
    private volatile MicrophoneCapture mic;
    private volatile boolean started;
    private volatile boolean closed;
    private volatile boolean failed;
    private volatile boolean cancelled;
    private volatile boolean lastFrameSent;
    private volatile String latestText = "";
    private volatile String errorMessage;

    DoubaoSaucAsrSession(AppConfig config, Consumer<String> onPartial) {
        this.config = config;
        this.onPartial = onPartial;
        this.useSequence = config.asrUrl().contains("_async");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    private enum AuthMode {
        API_KEY, LEGACY
    }

    private AuthMode resolveAuth() throws VoiceException {
        String auth = config.asrAuth();
        if ("apikey".equals(auth)) {
            if (config.hasDoubaoRealtimeAuth()) {
                return AuthMode.API_KEY;
            }
            throw new VoiceException("豆包 SAUC 鉴权配置缺失：doubao.asr.auth=apiKey，但未填写 doubao.apiKey。"
                    + "请填写新版 API Key，或将 doubao.asr.auth 改为 auto/appKey 并填写 appId 与 accessToken。");
        }
        if ("appkey".equals(auth)) {
            if (config.hasDoubaoLegacyAuth()) {
                return AuthMode.LEGACY;
            }
            throw new VoiceException("豆包 SAUC 鉴权配置缺失：doubao.asr.auth=appKey，但缺少 doubao.appId 或 doubao.accessToken。"
                    + "请补齐旧版控制台凭据，或将 doubao.asr.mode 改为 realtime 并使用 doubao.apiKey。");
        }
        if (config.hasDoubaoLegacyAuth()) {
            return AuthMode.LEGACY;
        }
        if (config.hasDoubaoRealtimeAuth()) {
            return AuthMode.API_KEY;
        }
        throw new VoiceException("未配置豆包语音识别凭据：请在 config.properties 填写 doubao.appId + doubao.accessToken（旧版 SAUC）"
                + "或 doubao.apiKey（新版）；也可以设置 voice.provider=file 使用离线文件语音，或直接用文字发言。");
    }

    VoiceInputSession start() throws VoiceException {
        AuthMode authMode = resolveAuth();
        URI uri;
        try {
            uri = URI.create(config.asrUrl());
        } catch (IllegalArgumentException e) {
            throw new VoiceException("豆包 SAUC 语音识别地址无效：" + config.asrUrl()
                    + "。请检查 doubao.asr.saucUrl，或将其留空使用默认地址。", e);
        }
        String requestId = UUID.randomUUID().toString();
        WebSocket.Builder builder = httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .header("X-Api-Resource-Id", config.asrResourceId())
                .header("X-Api-Request-Id", requestId)
                .header("X-Api-Sequence", "-1");
        if (authMode == AuthMode.LEGACY) {
            builder.header("X-Api-App-Key", config.doubaoAppId())
                    .header("X-Api-Access-Key", config.doubaoAccessToken());
        } else {
            builder.header("X-Api-Key", config.doubaoApiKey());
        }
        try {
            webSocket = builder.buildAsync(uri, this).get(12, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoiceException("连接豆包流式语音识别被中断。请重试一次；如果仍失败，可以直接用文字发言继续会议。", e);
        } catch (ExecutionException | TimeoutException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new VoiceException("无法连接豆包流式语音识别服务（" + config.asrUrl() + "）：" + shortMessage(cause)
                    + "。请检查网络、代理、鉴权方式与资源 ID；也可以直接用文字发言继续会议。", e);
        }

        byte[] firstFrame;
        try {
            String json = JsonUtil.COMPACT.toJson(buildFirstRequest());
            int flags = useSequence ? SaucProtocol.FLAG_POSITIVE_SEQUENCE : SaucProtocol.FLAG_NO_SEQUENCE;
            Integer seq = useSequence ? sequence.getAndIncrement() : null;
            firstFrame = SaucProtocol.buildMessage(SaucProtocol.MSG_FULL_CLIENT_REQUEST, flags, true, true, seq,
                    json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            closeQuietly();
            throw new VoiceException("构造语音识别请求失败：" + shortMessage(e)
                    + "。请重试，或直接用文字发言继续会议。", e);
        }
        if (!sendBinary(firstFrame)) {
            closeQuietly();
            throw new VoiceException(errorMessage != null ? errorMessage
                    : "发送语音识别初始化请求失败。请检查网络后重试，或直接用文字发言。");
        }

        try {
            mic = new MicrophoneCapture(config.audioInputDevice(), this::onAudio, this::onCaptureError);
            mic.start();
        } catch (VoiceException e) {
            closeQuietly();
            throw e;
        }

        synchronized (lock) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!started && !failed && !closed && System.nanoTime() < deadline) {
                long remain = deadline - System.nanoTime();
                try {
                    lock.wait(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remain)));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    cancel();
                    throw new VoiceException("等待语音识别结果被中断。请重试，或直接用文字发言。", e);
                }
            }
        }
        if (failed || !started) {
            String detail = errorMessage != null ? errorMessage
                    : "豆包流式语音识别未在 10 秒内返回首个结果。请检查网络、doubao.asr.resourceId 与鉴权方式；也可以直接用文字发言继续会议。";
            cancel();
            throw new VoiceException(detail);
        }
        return this;
    }

    private JsonObject buildFirstRequest() {
        JsonObject root = new JsonObject();
        JsonObject user = new JsonObject();
        user.addProperty("uid", "simmeeting");
        root.add("user", user);
        JsonObject audio = new JsonObject();
        audio.addProperty("format", "pcm");
        audio.addProperty("codec", "raw");
        audio.addProperty("rate", PcmAudio.SAMPLE_RATE);
        audio.addProperty("bits", 16);
        audio.addProperty("channel", 1);
        root.add("audio", audio);
        JsonObject request = new JsonObject();
        request.addProperty("model_name", "bigmodel");
        request.addProperty("enable_itn", true);
        request.addProperty("enable_punc", true);
        request.addProperty("enable_ddc", false);
        request.addProperty("show_utterances", true);
        request.addProperty("result_type", "full");
        request.addProperty("end_window_size", 800);
        root.add("request", request);
        return root;
    }

    private void onCaptureError(String message) {
        errorMessage = "录音中断：" + message + "。请检查麦克风后重试；也可以直接用文字发言继续会议。";
        failed = true;
        closed = true;
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    private void onAudio(byte[] chunk) {
        if (closed || failed || cancelled || lastFrameSent || webSocket == null) {
            return;
        }
        try {
            int flags = useSequence ? SaucProtocol.FLAG_POSITIVE_SEQUENCE : SaucProtocol.FLAG_NO_SEQUENCE;
            Integer seq = useSequence ? sequence.getAndIncrement() : null;
            byte[] frame = SaucProtocol.buildMessage(SaucProtocol.MSG_AUDIO_ONLY_REQUEST, flags, false, true, seq, chunk);
            sendBinary(frame);
        } catch (IOException e) {
            setSendError("音频打包失败：" + shortMessage(e));
        }
    }

    private boolean sendBinary(byte[] frame) {
        WebSocket ws = webSocket;
        if (ws == null) {
            return false;
        }
        synchronized (sendLock) {
            try {
                ws.sendBinary(ByteBuffer.wrap(frame), true).get(5, TimeUnit.SECONDS);
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                setSendError("发送语音数据被中断");
                return false;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                setSendError("发送语音数据失败：" + shortMessage(cause));
                return false;
            }
        }
    }

    private void setSendError(String message) {
        if (errorMessage == null) {
            errorMessage = "豆包流式语音识别连接异常（" + message + "）。请检查网络后重试；也可以直接用文字发言继续会议。";
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        this.webSocket = webSocket;
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
        byte[] bytes = new byte[data.remaining()];
        data.get(bytes);
        byte[] complete = null;
        synchronized (lock) {
            binaryAccumulator.write(bytes, 0, bytes.length);
            if (last) {
                complete = binaryAccumulator.toByteArray();
                binaryAccumulator.reset();
            }
        }
        if (complete != null) {
            handleFrame(complete);
        }
        webSocket.request(1);
        return null;
    }

    private void handleFrame(byte[] frameBytes) {
        try {
            SaucProtocol.ParsedFrame frame = SaucProtocol.parse(frameBytes);
            if (frame.isError()) {
                errorMessage = "豆包流式语音识别返回错误（code=" + frame.errorCode() + "）："
                        + shorten(frame.errorText(), 160)
                        + "。请检查鉴权信息、doubao.asr.resourceId 与模型开通状态；也可以直接用文字发言继续会议。";
                failed = true;
                closed = true;
                synchronized (lock) {
                    lock.notifyAll();
                }
                return;
            }
            if (frame.messageType() == SaucProtocol.MSG_SERVER_ACK) {
                return;
            }
            if (frame.messageType() != SaucProtocol.MSG_FULL_SERVER_RESPONSE || frame.json() == null) {
                return;
            }
            JsonObject root = JsonParser.parseString(frame.json()).getAsJsonObject();
            String code = stringValue(root, "code");
            if (!code.isEmpty() && !"0".equals(code) && !root.has("result")) {
                errorMessage = "豆包流式语音识别失败（code=" + code + "）：" + shorten(stringValue(root, "message"), 160)
                        + "。请检查鉴权、资源 ID 与开通状态；也可以直接用文字发言继续会议。";
                failed = true;
                closed = true;
                synchronized (lock) {
                    lock.notifyAll();
                }
                return;
            }
            String text = "";
            JsonElement resultEl = root.get("result");
            if (resultEl != null && resultEl.isJsonObject()) {
                JsonObject result = resultEl.getAsJsonObject();
                text = stringValue(result, "text");
                if (text.isBlank() && result.has("utterances") && result.get("utterances").isJsonArray()) {
                    StringBuilder joined = new StringBuilder();
                    result.getAsJsonArray("utterances").forEach(item -> {
                        if (item.isJsonObject()) {
                            String utterance = stringValue(item.getAsJsonObject(), "text");
                            if (!utterance.isBlank()) {
                                joined.append(utterance);
                            }
                        }
                    });
                    text = joined.toString();
                }
            }
            if (!text.isBlank()) {
                latestText = text.trim();
                if (onPartial != null) {
                    try {
                        onPartial.accept(latestText);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            boolean isLast = frame.isLast();
            JsonElement lastEl = root.get("is_last_package");
            if (lastEl != null && lastEl.isJsonPrimitive()) {
                try {
                    isLast = isLast || lastEl.getAsBoolean();
                } catch (RuntimeException ignored) {
                }
            }
            if (isLast) {
                closed = true;
            }
            started = true;
            synchronized (lock) {
                lock.notifyAll();
            }
            if (closed) {
                closeQuietly();
            }
        } catch (IOException | RuntimeException e) {
            errorMessage = "解析豆包流式语音识别响应失败（" + shortMessage(e)
                    + "）。请重试一次；如果仍失败，可以直接用文字发言继续会议。";
            failed = true;
            closed = true;
            synchronized (lock) {
                lock.notifyAll();
            }
        }
    }

    private static String stringValue(JsonObject object, String key) {
        if (object == null) {
            return "";
        }
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() || !element.isJsonPrimitive() ? "" : element.getAsString();
    }

    @Override
    public String finish() throws VoiceException {
        MicrophoneCapture localMic = mic;
        mic = null;
        if (localMic != null) {
            localMic.close();
        }
        if (webSocket != null && !closed && !failed && !lastFrameSent) {
            try {
                byte[] silence = PcmAudio.silence(400);
                int flags = useSequence ? SaucProtocol.FLAG_NEGATIVE_SEQUENCE : SaucProtocol.FLAG_LAST_NO_SEQUENCE;
                Integer seq = useSequence ? -sequence.getAndIncrement() : null;
                byte[] frame = SaucProtocol.buildMessage(SaucProtocol.MSG_AUDIO_ONLY_REQUEST, flags, false, true, seq, silence);
                lastFrameSent = true;
                sendBinary(frame);
            } catch (IOException e) {
                setSendError("发送结束帧失败：" + shortMessage(e));
            }
        }
        synchronized (lock) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(7);
            while (!closed && !failed && System.nanoTime() < deadline) {
                long remain = deadline - System.nanoTime();
                try {
                    lock.wait(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remain)));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        closeQuietly();
        if (!latestText.isBlank()) {
            return latestText;
        }
        if (errorMessage != null) {
            throw new VoiceException(errorMessage);
        }
        throw new VoiceException("没有识别到语音内容。请确认麦克风已打开、靠近麦克风并正常说话后重试；也可以直接用文字输入继续会议。");
    }

    @Override
    public void cancel() {
        cancelled = true;
        MicrophoneCapture localMic = mic;
        mic = null;
        if (localMic != null) {
            localMic.close();
        }
        closeQuietly();
    }

    private void closeQuietly() {
        WebSocket ws = webSocket;
        if (ws != null) {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(1, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                try {
                    ws.abort();
                } catch (RuntimeException ignoredAgain) {
                }
            }
        }
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        closed = true;
        if (statusCode != WebSocket.NORMAL_CLOSURE && errorMessage == null) {
            errorMessage = "豆包流式语音识别连接被关闭（状态码 " + statusCode
                    + (reason == null || reason.isBlank() ? "" : "：" + reason)
                    + "）。请检查鉴权信息与资源 ID 是否正确，或改用 realtime 模式/文字发言。";
        }
        synchronized (lock) {
            lock.notifyAll();
        }
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        if (errorMessage == null) {
            errorMessage = "豆包流式语音识别连接异常（" + shortMessage(error)
                    + "）。请检查网络后重试；也可以直接用文字发言继续会议。";
        }
        failed = true;
        closed = true;
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    private static String shorten(String value, int max) {
        if (value == null) {
            return "";
        }
        String clean = value.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max) + "…";
    }

    private static String shortMessage(Throwable cause) {
        String message = cause == null ? null : cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause == null ? "未知错误" : cause.getClass().getSimpleName();
        }
        return shorten(message, 100);
    }
}
