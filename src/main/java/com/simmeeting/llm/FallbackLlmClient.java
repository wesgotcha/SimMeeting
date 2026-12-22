package com.simmeeting.llm;

import com.simmeeting.exception.LlmException;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;

/**
 * 在线 LLM 失败后的自动降级封装：调用主策略，失败则改用 Mock 并在回复中附带提示。
 */
public class FallbackLlmClient implements LlmClient {
    private final LlmClient primary;
    private final LlmClient fallback;

    public FallbackLlmClient(LlmClient primary, LlmClient fallback) {
        this.primary = primary;
        this.fallback = fallback;
    }

    @Override
    public LlmReply complete(LlmRequest request) throws LlmException {
        try {
            return primary.complete(request);
        } catch (LlmException e) {
            LlmReply mock = fallback.complete(request);
            String notice = "在线 LLM 调用失败（" + e.getBriefReason() + "）。已自动切换到 Mock 离线模式完成本次发言；"
                    + "下一轮会重新尝试在线服务，请检查网络、API Key 或账户额度。";
            return new LlmReply(mock.content(), mock.engine(), true, notice);
        }
    }

    @Override
    public String engineName() {
        return primary.engineName() + "（失败自动降级 Mock）";
    }
}
