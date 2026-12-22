package com.simmeeting.voice;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.simmeeting.config.AppConfig;
import com.simmeeting.exception.VoiceException;
import com.simmeeting.util.JsonUtil;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * 豆包新版实时语音识别（纯 JSON 文本帧）：wss://openspeech.bytedance.com/api/v3/speech-to-text/realtime。
 * 连接后发送 session.create，随后按 100ms 分包发送 input_audio_buffer.append（Base64 PCM），
 * 服务端通过 server_vad 断句并推送 partial/completed 文本。
 */
final class DoubaoRealtimeAsrSession implements VoiceInputSession, WebSocket.Listener {
    private static final int CHUNK_BYTES = PcmAudio.BYTES_PER_MS * 100;

    private final AppConfig config;
    private final Consumer<String> onPartial;
    private final HttpClient httpClient;
    private final Object lock = new Object();
    private final Object sendLock = new Object();
    private final List<String> completed = new ArrayList<>();
    private final StringBuilder textAccumulator = new StringBuilder();

    private volatile WebSocket webSocket;
    private volatile MicrophoneCapture mic;
    private volatile boolean created;
    private volatile boolean closed;
    private volatile boolean failed;
    private volatile boolean cancelled;
    private volatile String partial = "";
    private volatile String errorMessage;

    DoubaoRealtimeAsrSession(AppConfig config, Consumer<String> onPartial) {
        this.config = config;
        this.onPartial = onPartial;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    VoiceInputSession start() throws VoiceException {
        String apiKey = config.doubaoApiKey();
        if (apiKey.isEmpty()) {
            throw new VoiceException("未配置豆包语音 API Key：请在 config.properties 填写 doubao.apiKey（新版控制台“API Key 管理”获取），"
                    + "或设置 voice.provider=file 使用离线文件语音，也可以直接用文字发言。");
        }
        URI uri;
        try {
            uri = URI.create(config.asrUrl());
        } catch (IllegalArgumentException e) {
            throw new VoiceException("豆包实时语音识别地址无效：" + config.asrUrl()
                    + "。请检查 config.properties 中的 doubao.asr.url，或将其留空使用默认地址。", e);
        }
        try {
            webSocket = httpClient.newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .header("X-Api-Key", apiKey)
                    .buildAsync(uri, this)
                    .get(12, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoiceException("连接豆包实时语音识别被中断。请重试一次；如果仍失败，可以直接用文字发言继续会议。", e);
        } catch (ExecutionException | TimeoutException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new VoiceException("无法连接豆包实时语音识别服务（" + config.asrUrl() + "）："
                    + shortMessage(cause) + "。请检查网络、代理与 doubao.apiKey；也可以直接用文字发言继续会议。", e);
        }

        if (!sendJson(buildSessionCreate(), true)) {
            cancel();
            throw new VoiceException(errorMessage != null ? errorMessage
                    : "发送语音识别初始化请求失败。请检查网络后重试，或直接用文字发言。");
        }

        synchronized (lock) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (!created && !failed && !closed && errorMessage == null) {
                long remain = deadline - System.nanoTime();
                if (remain <= 0) {
                    break;
                }
                try {
                    lock.wait(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remain)));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    cancel();
                    throw new VoiceException("等待语音识别会话建立被中断。请重试，或直接用文字发言。", e);
                }
            }
        }
        if (!created || failed) {
            String detail = errorMessage != null ? errorMessage
                    : "建立语音识别会话超时（8 秒）。请检查网络与豆包语音服务状态；也可以直接用文字发言继续会议。";
            cancel();
            throw new VoiceException(detail);
        }

        try {
            mic = new MicrophoneCapture(config.audioInputDevice(), this::onAudio, this::onCaptureError);
            mic.start();
        } catch (VoiceException e) {
            cancel();
            throw e;
        }
        return this;
    }

    private String buildSessionCreate() {
        JsonObject root = new JsonObject();
        root.addProperty("type", "session.create");
        root.addProperty("event_id", UUID.randomUUID().toString());
        JsonObject session = new JsonObject();
        session.addProperty("type", "transcription");
        JsonObject audio = new JsonObject();
        JsonObject input = new JsonObject();
        JsonObject format = new JsonObject();
        format.addProperty("type", "pcm");
        format.addProperty("rate", PcmAudio.SAMPLE_RATE);
        input.add("format", format);
        JsonObject transcription = new JsonObject();
        transcription.addProperty("model", config.asrRealtimeModel());
        transcription.addProperty("delay", "high");
        input.add("transcription", transcription);
        JsonObject turnDetection = new JsonObject();
        turnDetection.addProperty("type", "server_vad");
        turnDetection.addProperty("silence_duration_ms", 900);
        input.add("turn_detection", turnDetection);
        audio.add("input", input);
        session.add("audio", audio);
        root.add("session", session);
        return JsonUtil.COMPACT.toJson(root);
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
        if (closed || failed || cancelled || webSocket == null) {
            return;
        }
        JsonObject root = new JsonObject();
        root.addProperty("type", "input_audio_buffer.append");
        root.addProperty("audio", Base64.getEncoder().encodeToString(chunk));
        sendJson(JsonUtil.COMPACT.toJson(root), false);
    }

    private boolean sendJson(String json, boolean markFailure) {
        WebSocket ws = webSocket;
        if (ws == null) {
            return false;
        }
        synchronized (sendLock) {
            try {
                ws.sendText(json, true).get(5, TimeUnit.SECONDS);
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                setSendError("发送语音数据被中断");
                return false;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                setSendError("发送语音数据失败：" + shortMessage(cause));
                if (markFailure) {
                    failed = true;
                    closed = true;
                    synchronized (lock) {
                        lock.notifyAll();
                    }
                }
                return false;
            }
        }
    }

    private void setSendError(String message) {
        if (errorMessage == null) {
            errorMessage = "豆包语音识别连接异常（" + message + "）。请检查网络后重试；也可以直接用文字发言继续会议。";
        }
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        this.webSocket = webSocket;
        webSocket.request(1);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        String eventJson = null;
        synchronized (lock) {
            textAccumulator.append(data);
            if (last) {
                eventJson = textAccumulator.toString();
                textAccumulator.setLength(0);
            }
        }
        if (eventJson != null) {
            handleEvent(eventJson);
        }
        webSocket.request(1);
        return null;
    }

    private void handleEvent(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            String type = stringValue(root, "type");
            switch (type) {
                case "session.created" -> {
                    created = true;
                    synchronized (lock) {
                        lock.notifyAll();
                    }
                }
                case "conversation.item.input_audio_transcription.partial" -> {
                    synchronized (lock) {
                        partial = stringValue(root, "partial_transcript");
                    }
                    emitPartial();
                }
                case "conversation.item.input_audio_transcription.completed" -> {
                    String transcript = stringValue(root, "transcript").trim();
                    synchronized (lock) {
                        if (!transcript.isEmpty() && (completed.isEmpty() || !completed.get(completed.size() - 1).equals(transcript))) {
                            completed.add(transcript);
                        }
                        partial = "";
                    }
                    emitPartial();
                }
                case "error" -> {
                    errorMessage = describeError(root);
                    synchronized (lock) {
                        lock.notifyAll();
                    }
                }
                case "session.failed" -> {
                    errorMessage = describeError(root);
                    failed = true;
                    closed = true;
                    synchronized (lock) {
                        lock.notifyAll();
                    }
                }
                case "session.closed" -> {
                    closed = true;
                    synchronized (lock) {
                        lock.notifyAll();
                    }
                }
                default -> {
                    // 其余事件（speech_started / committed 等）不影响文本收集
                }
            }
        } catch (RuntimeException ignored) {
            // 单条事件 JSON 异常不应终止整个会话
        }
    }

    private String describeError(JsonObject root) {
        JsonObject error = root.has("error") && root.get("error").isJsonObject()
                ? root.getAsJsonObject("error") : root;
        String code = stringValue(error, "code");
        String message = stringValue(error, "message");
        String detail = (code.isEmpty() ? "" : "错误码 " + code + "：") + (message.isEmpty() ? "未知错误" : message);
        return "豆包实时语音识别返回错误（" + detail + "）。请检查 doubao.apiKey、服务开通状态与账户额度；也可以直接用文字发言继续会议。";
    }

    private static String stringValue(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || element.isJsonNull() || !element.isJsonPrimitive() ? "" : element.getAsString();
    }

    private void emitPartial() {
        String combined = combinedText();
        if (onPartial != null && !combined.isEmpty()) {
            try {
                onPartial.accept(combined);
            } catch (RuntimeException ignored) {
                // UI 回调异常不能影响识别线程
            }
        }
    }

    private String combinedText() {
        StringBuilder sb = new StringBuilder();
        synchronized (lock) {
            for (String part : completed) {
                sb.append(part);
            }
            if (!partial.isEmpty() && (sb.length() == 0 || !sb.toString().endsWith(partial))) {
                sb.append(partial);
            }
        }
        return sb.toString().trim();
    }

    @Override
    public String finish() throws VoiceException {
        MicrophoneCapture localMic = mic;
        mic = null;
        if (localMic != null) {
            localMic.close();
        }
        if (webSocket != null && !closed) {
            JsonObject close = new JsonObject();
            close.addProperty("type", "session.close");
            close.addProperty("event_id", UUID.randomUUID().toString());
            sendJson(JsonUtil.COMPACT.toJson(close), false);
        }
        synchronized (lock) {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(4500);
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
        String result = combinedText();
        if (result.isEmpty()) {
            if (errorMessage != null) {
                throw new VoiceException(errorMessage);
            }
            throw new VoiceException("没有识别到语音内容。请确认麦克风已打开、靠近麦克风并正常说话后重试；也可以直接用文字输入继续会议。");
        }
        return result;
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

    private static String shortMessage(Throwable cause) {
        String message = cause == null ? null : cause.getMessage();
        if (message == null || message.isBlank()) {
            return cause == null ? "未知错误" : cause.getClass().getSimpleName();
        }
        String clean = message.replaceAll("\\s+", " ").trim();
        return clean.length() <= 100 ? clean : clean.substring(0, 100) + "…";
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        closed = true;
        if (statusCode != WebSocket.NORMAL_CLOSURE && errorMessage == null) {
            errorMessage = "豆包实时语音识别连接被关闭（状态码 " + statusCode + (reason == null || reason.isBlank() ? "" : "：" + reason)
                    + "）。请检查 doubao.apiKey 与服务状态后重试；也可以直接用文字发言继续会议。";
        }
        synchronized (lock) {
            lock.notifyAll();
        }
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        if (errorMessage == null) {
            errorMessage = "豆包实时语音识别连接异常（" + shortMessage(error) + "）。请检查网络后重试；也可以直接用文字发言继续会议。";
        }
        failed = true;
        closed = true;
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    @Override
    public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
        webSocket.request(1);
        return null;
    }
}
