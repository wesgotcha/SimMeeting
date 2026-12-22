package com.simmeeting.config;

import com.simmeeting.model.Role;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * 统一配置入口：默认值 <- config.properties <- 环境变量。密钥只保存在内存，不写入日志。
 */
public class AppConfig {
    public static final String DEFAULT_DEEPSEEK_BASE = "https://api.deepseek.com";
    public static final String DEFAULT_DEEPSEEK_MODEL = "deepseek-flash";
    public static final String DEFAULT_ASR_REALTIME_URL = "wss://openspeech.bytedance.com/api/v3/speech-to-text/realtime";
    public static final String DEFAULT_ASR_SAUC_URL = "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel";
    public static final String DEFAULT_TTS_V3_BASE = "https://voice.cn-beijing.volces.com";
    public static final String DEFAULT_TTS_V2_URL = "https://openspeech.bytedance.com/api/v3/tts/unidirectional";
    public static final String DEFAULT_TTS_V2_RESOURCE_ID = "seed-tts-2.0";
    public static final String DEFAULT_TTS_V1_URL = "https://openspeech.bytedance.com/api/v1/tts";
    public static final String DEFAULT_TTS_MODEL = "doubao-seed-tts-3.0";
    public static final String DEFAULT_RESOURCE_ID = "volc.bigasr.sauc.duration";

    private final Properties props = new Properties();
    private final Map<String, String> voiceOverrides = new LinkedHashMap<>();
    private boolean configFileFound;
    private String deepseekKeySource = "";
    private String doubaoKeySource = "";
    private String doubaoLegacySource = "";

    private AppConfig() {
    }

    public static AppConfig defaults() {
        AppConfig config = new AppConfig();
        config.applyBuiltIns();
        config.applyEnvironment();
        return config;
    }

    public static AppConfig load(Path configFile) {
        AppConfig config = new AppConfig();
        config.applyBuiltIns();
        if (configFile != null && Files.isRegularFile(configFile)) {
            config.configFileFound = true;
            try (Reader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
                config.props.load(reader);
            } catch (IOException e) {
                throw new IllegalStateException("读取配置文件失败：" + configFile
                        + "。请检查文件编码（建议 UTF-8）和读取权限。", e);
            }
            config.recordFileSources();
        }
        config.readVoiceOverrides();
        config.applyEnvironment();
        config.readVoiceOverrides();
        return config;
    }

    private void applyBuiltIns() {
        props.setProperty("llm.provider", "auto");
        props.setProperty("deepseek.apiKey", "");
        props.setProperty("deepseek.baseUrl", DEFAULT_DEEPSEEK_BASE);
        props.setProperty("deepseek.model", DEFAULT_DEEPSEEK_MODEL);
        props.setProperty("deepseek.timeoutSeconds", "30");
        props.setProperty("deepseek.maxTokens", "800");
        props.setProperty("deepseek.temperature", "0.8");
        props.setProperty("deepseek.disableThinking", "true");
        props.setProperty("llm.fallbackToMock", "true");

        props.setProperty("voice.provider", "auto");
        props.setProperty("doubao.apiKey", "");
        props.setProperty("doubao.appId", "");
        props.setProperty("doubao.accessToken", "");
        props.setProperty("doubao.asr.mode", "realtime");
        props.setProperty("doubao.asr.url", DEFAULT_ASR_REALTIME_URL);
        props.setProperty("doubao.asr.saucUrl", DEFAULT_ASR_SAUC_URL);
        props.setProperty("doubao.asr.auth", "auto");
        props.setProperty("doubao.asr.realtimeModel", "seed-asr-realtime-2.0");
        props.setProperty("doubao.asr.resourceId", DEFAULT_RESOURCE_ID);
        props.setProperty("doubao.tts.mode", "v2");
        props.setProperty("doubao.tts.modelId", DEFAULT_TTS_MODEL);
        props.setProperty("doubao.tts.v3BaseUrl", DEFAULT_TTS_V3_BASE);
        props.setProperty("doubao.tts.v2Url", DEFAULT_TTS_V2_URL);
        props.setProperty("doubao.tts.v2ResourceId", DEFAULT_TTS_V2_RESOURCE_ID);
        props.setProperty("doubao.tts.v1Url", DEFAULT_TTS_V1_URL);
        props.setProperty("doubao.tts.cluster", "volcano_tts");

        props.setProperty("audio.inputDevice", "");
    }

    private void recordFileSources() {
        if (!value("deepseek.apiKey").isEmpty()) {
            deepseekKeySource = "配置文件";
        }
        if (!value("doubao.apiKey").isEmpty()) {
            doubaoKeySource = "配置文件";
        }
        if (!value("doubao.appId").isEmpty() && !value("doubao.accessToken").isEmpty()) {
            doubaoLegacySource = "配置文件";
        }
    }

    private void readVoiceOverrides() {
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("doubao.voice.")) {
                String roleId = key.substring("doubao.voice.".length()).trim();
                String value = props.getProperty(key, "").trim();
                if (!roleId.isEmpty() && !value.isEmpty()) {
                    voiceOverrides.put(roleId, value);
                }
            }
        }
    }

    private void applyEnvironment() {
        overrideFromEnv("LLM_PROVIDER", "llm.provider");
        overrideFromEnv("DEEPSEEK_API_KEY", "deepseek.apiKey");
        overrideFromEnv("DEEPSEEK_BASE_URL", "deepseek.baseUrl");
        overrideFromEnv("DEEPSEEK_MODEL", "deepseek.model");
        overrideFromEnv("VOICE_PROVIDER", "voice.provider");
        overrideFromEnv("DOUBAO_API_KEY", "doubao.apiKey");
        overrideFromEnv("DOUBAO_APP_ID", "doubao.appId");
        overrideFromEnv("DOUBAO_ACCESS_TOKEN", "doubao.accessToken");
        overrideFromEnv("DOUBAO_ASR_MODE", "doubao.asr.mode");
        overrideFromEnv("DOUBAO_TTS_MODE", "doubao.tts.mode");
        overrideFromEnv("DOUBAO_RESOURCE_ID", "doubao.asr.resourceId");
        if (envNonBlank("DEEPSEEK_API_KEY")) {
            deepseekKeySource = "环境变量 DEEPSEEK_API_KEY";
        }
        if (envNonBlank("DOUBAO_API_KEY")) {
            doubaoKeySource = "环境变量 DOUBAO_API_KEY";
        }
        if (envNonBlank("DOUBAO_APP_ID") || envNonBlank("DOUBAO_ACCESS_TOKEN")) {
            doubaoLegacySource = "环境变量 DOUBAO_APP_ID / DOUBAO_ACCESS_TOKEN";
        }
    }

    private static boolean envNonBlank(String envName) {
        String value = System.getenv(envName);
        return value != null && !value.isBlank();
    }

    private void overrideFromEnv(String envName, String propertyKey) {
        String value = System.getenv(envName);
        if (value != null && !value.isBlank()) {
            props.setProperty(propertyKey, value.trim());
        }
    }

    public boolean isConfigFileFound() {
        return configFileFound;
    }

    private String value(String key) {
        String raw = props.getProperty(key);
        return raw == null ? "" : raw.trim();
    }

    private int intValue(String key, int fallback, int min, int max) {
        try {
            int parsed = Integer.parseInt(value(key));
            return Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private double doubleValue(String key, double fallback) {
        try {
            return Double.parseDouble(value(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private boolean boolValue(String key, boolean fallback) {
        String raw = value(key);
        if (raw.isEmpty()) {
            return fallback;
        }
        return raw.equalsIgnoreCase("true") || raw.equals("1") || raw.equalsIgnoreCase("yes");
    }

    public String llmProvider() {
        return value("llm.provider").toLowerCase();
    }

    public String deepseekApiKey() {
        return value("deepseek.apiKey");
    }

    public String deepseekBaseUrl() {
        return value("deepseek.baseUrl");
    }

    public String deepseekModel() {
        return value("deepseek.model");
    }

    public int deepseekTimeoutSeconds() {
        return intValue("deepseek.timeoutSeconds", 30, 5, 120);
    }

    public int deepseekMaxTokens() {
        return intValue("deepseek.maxTokens", 800, 80, 2000);
    }

    public double deepseekTemperature() {
        return Math.max(0.0, Math.min(1.5, doubleValue("deepseek.temperature", 0.8)));
    }

    public boolean deepseekDisableThinking() {
        return boolValue("deepseek.disableThinking", true);
    }

    public boolean fallbackToMock() {
        return boolValue("llm.fallbackToMock", true);
    }

    public boolean hasDeepSeekKey() {
        return !deepseekApiKey().isEmpty();
    }

    public String voiceProvider() {
        return value("voice.provider").toLowerCase();
    }

    public String doubaoApiKey() {
        return value("doubao.apiKey");
    }

    public String doubaoAppId() {
        return value("doubao.appId");
    }

    public String doubaoAccessToken() {
        return value("doubao.accessToken");
    }

    public String asrMode() {
        String mode = value("doubao.asr.mode").toLowerCase();
        return "sauc".equals(mode) ? "sauc" : "realtime";
    }

    public String asrUrl() {
        String mode = asrMode();
        String key = "sauc".equals(mode) ? "doubao.asr.saucUrl" : "doubao.asr.url";
        String url = value(key);
        if (url.isEmpty()) {
            return "sauc".equals(mode) ? DEFAULT_ASR_SAUC_URL : DEFAULT_ASR_REALTIME_URL;
        }
        return url;
    }

    public String asrRealtimeModel() {
        String model = value("doubao.asr.realtimeModel");
        return model.isEmpty() ? "seed-asr-realtime-2.0" : model;
    }

    public String asrAuth() {
        return value("doubao.asr.auth").toLowerCase();
    }

    public String asrResourceId() {
        String id = value("doubao.asr.resourceId");
        return id.isEmpty() ? DEFAULT_RESOURCE_ID : id;
    }

    public String ttsMode() {
        String mode = value("doubao.tts.mode").toLowerCase();
        if ("v1".equals(mode)) {
            return "v1";
        }
        return "v3".equals(mode) ? "v3" : "v2";
    }

    public String ttsModelId() {
        String id = value("doubao.tts.modelId");
        return id.isEmpty() ? DEFAULT_TTS_MODEL : id;
    }

    public String ttsV3BaseUrl() {
        String url = value("doubao.tts.v3BaseUrl");
        return url.isEmpty() ? DEFAULT_TTS_V3_BASE : url;
    }

    public String ttsV2Url() {
        String url = value("doubao.tts.v2Url");
        return url.isEmpty() ? DEFAULT_TTS_V2_URL : url;
    }

    public String ttsV2ResourceId() {
        String id = value("doubao.tts.v2ResourceId");
        return id.isEmpty() ? DEFAULT_TTS_V2_RESOURCE_ID : id;
    }

    public String ttsV1Url() {
        String url = value("doubao.tts.v1Url");
        return url.isEmpty() ? DEFAULT_TTS_V1_URL : url;
    }

    public String ttsCluster() {
        String cluster = value("doubao.tts.cluster");
        return cluster.isEmpty() ? "volcano_tts" : cluster;
    }

    public String audioInputDevice() {
        return value("audio.inputDevice");
    }

    public String deepseekKeySource() {
        return deepseekKeySource == null ? "" : deepseekKeySource;
    }

    public String doubaoKeySource() {
        return doubaoKeySource == null ? "" : doubaoKeySource;
    }

    public String doubaoLegacySource() {
        return doubaoLegacySource == null ? "" : doubaoLegacySource;
    }

    public boolean hasDoubaoLegacyAuth() {
        return !doubaoAppId().isEmpty() && !doubaoAccessToken().isEmpty();
    }

    public boolean hasDoubaoRealtimeAuth() {
        return !doubaoApiKey().isEmpty();
    }

    public boolean hasDoubaoSaucAuth() {
        String auth = asrAuth();
        if ("apikey".equals(auth)) {
            return hasDoubaoRealtimeAuth();
        }
        if ("appkey".equals(auth)) {
            return hasDoubaoLegacyAuth();
        }
        return hasDoubaoLegacyAuth() || hasDoubaoRealtimeAuth();
    }

    public boolean hasDoubaoV2TtsAuth() {
        return hasDoubaoRealtimeAuth();
    }

    public boolean hasDoubaoV3TtsAuth() {
        return hasDoubaoRealtimeAuth();
    }

    public boolean hasDoubaoV1TtsAuth() {
        return hasDoubaoLegacyAuth();
    }

    public boolean isDoubaoCredentialsComplete() {
        boolean asrOk = "sauc".equals(asrMode()) ? hasDoubaoSaucAuth() : hasDoubaoRealtimeAuth();
        String ttsMode = ttsMode();
        boolean ttsOk = "v1".equals(ttsMode) ? hasDoubaoV1TtsAuth()
                : "v3".equals(ttsMode) ? hasDoubaoV3TtsAuth() : hasDoubaoV2TtsAuth();
        return asrOk && ttsOk;
    }

    public String voiceIdFor(Role role, String mode) {
        String override = voiceOverrides.get(role.getId());
        if (override != null && !override.isEmpty()) {
            return override;
        }
        if ("v1".equals(mode)) {
            return role.getV1VoiceId();
        }
        if ("v3".equals(mode)) {
            return role.getV3VoiceId();
        }
        return role.getV2VoiceId();
    }

    public Map<String, String> voiceOverrides() {
        return Map.copyOf(voiceOverrides);
    }
}
