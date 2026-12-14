package com.lxc.speccoder.token;

import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 按会话（threadId）聚合 LLM 调用产生的 token 用量，并可细拆到各个 Agent。
 */
@Component
public class TokenUsageTracker {

    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

    /** 记录一次 LLM 调用的 token 用量；threadId 为空时忽略（例如调试端点的散调用）。 */
    public void record(String threadId, String agent, Integer inputTokens, Integer outputTokens) {
        if (threadId == null || threadId.isBlank()) {
            return;
        }
        sessions.computeIfAbsent(threadId, k -> new Session())
                .add(agent, nz(inputTokens), nz(outputTokens));
    }

    public TokenUsageSnapshot snapshot(String threadId) {
        Session s = sessions.get(threadId);
        return s == null ? TokenUsageSnapshot.empty() : s.snapshot();
    }

    /** 会话回收时清理。 */
    public void clear(String threadId) {
        sessions.remove(threadId);
    }

    private static long nz(Integer v) {
        return v == null ? 0 : v;
    }

    /** 单会话聚合：总量 + 按 Agent 拆分。 */
    private static final class Session {
        private final Map<String, long[]> perAgent = new HashMap<>(); // [input, output]
        private long input = 0;
        private long output = 0;

        synchronized void add(String agent, long in, long out) {
            input += in;
            output += out;
            if (agent != null && !agent.isBlank()) {
                long[] a = perAgent.computeIfAbsent(agent, k -> new long[2]);
                a[0] += in;
                a[1] += out;
            }
        }

        synchronized TokenUsageSnapshot snapshot() {
            List<AgentTokenUsage> agents = perAgent.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .map(e -> new AgentTokenUsage(e.getKey(), e.getValue()[0], e.getValue()[1]))
                    .toList();
            return new TokenUsageSnapshot(input, output, input + output, agents);
        }
    }
}
