package com.lxc.speccoder.token;

import java.util.List;

/** 某会话的 token 消耗统计快照。 */
public record TokenUsageSnapshot(
        long inputTokens,
        long outputTokens,
        long totalTokens,
        List<AgentTokenUsage> agents
) {
    public static TokenUsageSnapshot empty() {
        return new TokenUsageSnapshot(0, 0, 0, List.of());
    }
}
