package com.lxc.speccoder.utils;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public class TurnSummaryLogger {

    private static final Logger log = LoggerFactory.getLogger("TOOL");

    /**
     * 从本轮新增的 AiMessage 中提取工具调用并汇总
     * @param turnId      轮次
     * @param toolResults 本轮工具执行结果（可从 ChatMemory 新增的 ToolExecutionResultMessage 中获取）
     */
    public static void summarize(String turnId,
                                 List<AiMessage> assistantMessages,
                                 List<ToolExecutionResultMessage> toolResults) {
        List<String> calls = assistantMessages.stream()
                .filter(m -> m.toolExecutionRequests() != null)
                .flatMap(m -> m.toolExecutionRequests().stream())
                .map(r -> r.name() + "(" + r.arguments() + ")")
                .toList();

        log.info("[TURN] turn={} toolCalls={} results={}",
                turnId, calls, toolResults.size());

        // 可选：逐条打详细
        for (int i = 0; i < calls.size(); i++) {
            String resultPreview = i < toolResults.size()
                    ? truncate(toolResults.get(i).text(), 120) : "NO_RESULT";
            log.info("[TURN]   ├─ {} => {}", calls.get(i), resultPreview);
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "null";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}