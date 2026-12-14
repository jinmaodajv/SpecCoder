package com.lxc.speccoder.token;

import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.listener.ChatModelResponseContext;
import dev.langchain4j.model.output.TokenUsage;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

/**
 * 由 LangChain4j Spring Boot 自动收集并注册到所有自动配置的 ChatModel 上，
 * 在每次 LLM 响应后累加 token 用量。
 *
 * <p>归属：{@code threadId} 由 {@code GraphProgress.around} 在节点执行期间写入 MDC，
 * {@code aiServiceName} 由各图节点写入 MDC。
 */
@Component
public class TokenCountingListener implements ChatModelListener {

    private final TokenUsageTracker tracker;

    public TokenCountingListener(TokenUsageTracker tracker) {
        this.tracker = tracker;
    }

    @Override
    public void onResponse(ChatModelResponseContext responseContext) {
        TokenUsage usage = responseContext.chatResponse().tokenUsage();
        if (usage == null) {
            return;
        }
        tracker.record(MDC.get("threadId"), MDC.get("aiServiceName"),
                usage.inputTokenCount(), usage.outputTokenCount());
    }
}
