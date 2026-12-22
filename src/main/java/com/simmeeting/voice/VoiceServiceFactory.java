package com.simmeeting.voice;

import com.simmeeting.config.AppConfig;
import com.simmeeting.config.AppPaths;

/**
 * Factory 模式：根据配置与凭据完整度选择豆包云端语音或离线文件语音，并给出界面状态说明。
 */
public final class VoiceServiceFactory {
    public record VoiceRuntime(VoiceService service, String displayName, String statusNote, boolean cloudActive) {
    }

    private VoiceServiceFactory() {
    }

    public static VoiceRuntime create(AppConfig config, AppPaths paths) {
        String provider = config.voiceProvider();
        if ("file".equals(provider)) {
            return fileRuntime(paths, "已按配置使用文件语音（离线演示）：语音发言读取 data/voice/mock_transcript.txt，"
                    + "AI 语音回复写入 data/voice/out/*.wav。填写豆包凭据并重启可切换为真实语音。");
        }
        if (config.isDoubaoCredentialsComplete()) {
            DoubaoVoiceService service = new DoubaoVoiceService(config);
            String note = "已接入豆包语音（" + config.asrMode() + " + TTS " + config.ttsMode()
                    + "）。语音发言会调用流式识别，AI 回复通过豆包语音合成播放；任何失败会自动退回文字。";
            return new VoiceRuntime(service, service.providerName(), note, true);
        }
        String missing = describeMissing(config);
        if ("doubao".equals(provider)) {
            return fileRuntime(paths, "已选择豆包语音，但凭据不完整（" + missing + "），已回退文件语音（离线演示）。"
                    + "请按 config.example.properties 补齐 doubao.* 配置后重启。");
        }
        return fileRuntime(paths, "未配置完整的豆包语音凭据（" + missing + "），当前使用文件语音（离线演示）。"
                + "语音发言读取 data/voice/mock_transcript.txt，AI 语音回复写入 data/voice/out/*.wav；"
                + "补齐凭据并重启即可启用真实语音。");
    }

    private static VoiceRuntime fileRuntime(AppPaths paths, String note) {
        FileVoiceService service = new FileVoiceService(paths.voiceDir(), true);
        return new VoiceRuntime(service, service.providerName(), note, false);
    }

    private static String describeMissing(AppConfig config) {
        StringBuilder missing = new StringBuilder();
        boolean asrOk = "sauc".equals(config.asrMode())
                ? config.hasDoubaoSaucAuth() : config.hasDoubaoRealtimeAuth();
        if (!asrOk) {
            if ("sauc".equals(config.asrMode())) {
                missing.append("流式识别 SAUC 需要 doubao.appId + doubao.accessToken（或新版 doubao.apiKey）");
            } else {
                missing.append("实时识别需要 doubao.apiKey");
            }
        }
        String ttsMode = config.ttsMode();
        boolean ttsOk = "v1".equals(ttsMode) ? config.hasDoubaoV1TtsAuth()
                : "v3".equals(ttsMode) ? config.hasDoubaoV3TtsAuth() : config.hasDoubaoV2TtsAuth();
        if (!ttsOk) {
            if (missing.length() > 0) {
                missing.append("；");
            }
            if ("v1".equals(ttsMode)) {
                missing.append("TTS V1 需要 doubao.appId + doubao.accessToken");
            } else if ("v3".equals(ttsMode)) {
                missing.append("TTS 3.0 需要 doubao.apiKey");
            } else {
                missing.append("TTS 2.0 需要 doubao.apiKey");
            }
        }
        return missing.length() == 0 ? "未知凭据缺失" : missing.toString();
    }
}
