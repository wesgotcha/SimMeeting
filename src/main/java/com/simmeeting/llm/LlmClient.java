package com.simmeeting.llm;

import com.simmeeting.exception.LlmException;
import com.simmeeting.model.LlmReply;
import com.simmeeting.model.LlmRequest;

/**
 * Strategy 模式：LLM 调用策略。HttpLlmClient 调真实 API，MockLlmClient 离线模拟。
 */
public interface LlmClient {
    LlmReply complete(LlmRequest request) throws LlmException;

    String engineName();
}
