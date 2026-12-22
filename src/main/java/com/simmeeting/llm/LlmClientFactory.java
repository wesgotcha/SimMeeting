package com.simmeeting.llm;

import com.simmeeting.config.AppConfig;

/**
 * Factory 模式：根据配置选择 LLM 策略，并返回界面展示所需的运行状态说明。
 */
public final class LlmClientFactory {
    public record LlmRuntime(LlmClient client, String displayName, String statusNote, boolean onlineConfigured) {
    }

    private LlmClientFactory() {
    }

    public static LlmRuntime create(AppConfig config) {
        String provider = config.llmProvider();
        if ("mock".equals(provider)) {
            return new LlmRuntime(new MockLlmClient(), "Mock 离线", "已按配置使用 Mock 离线模式，不发起网络请求。", false);
        }
        if (!config.hasDeepSeekKey()) {
            String note = "http".equals(provider)
                    ? "已选择在线 LLM，但未填写 deepseek.apiKey，已自动使用 Mock 离线模式。请在 config.properties 填写后重启。"
                    : "未填写 DeepSeek API Key，当前使用 Mock 离线模式；填写 config.properties 后重启即可接入在线 LLM。";
            return new LlmRuntime(new MockLlmClient(), "Mock 离线", note, false);
        }
        HttpLlmClient http = new HttpLlmClient(
                config.deepseekBaseUrl(),
                config.deepseekApiKey(),
                config.deepseekModel(),
                config.deepseekTimeoutSeconds(),
                config.deepseekMaxTokens(),
                config.deepseekTemperature(),
                config.deepseekDisableThinking(),
                600
        );
        if (config.fallbackToMock()) {
            return new LlmRuntime(new FallbackLlmClient(http, new MockLlmClient()),
                    "DeepSeek 在线（失败自动降级）",
                    "已接入 DeepSeek（模型 " + config.deepseekModel() + "）；超时 " + config.deepseekTimeoutSeconds()
                            + " 秒，失败重试 1 次，仍失败会自动切换到 Mock 继续会议。",
                    true);
        }
        return new LlmRuntime(http, "DeepSeek 在线",
                "已接入 DeepSeek（模型 " + config.deepseekModel() + "）；失败重试 1 次，不自动降级。", true);
    }
}
