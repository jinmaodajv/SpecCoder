package com.lxc.speccoder.service;

import com.lxc.speccoder.assistant.DevAssistant;
import com.lxc.speccoder.utils.TurnSummaryLogger;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class CodingAssistantService {

    @Autowired
    private final DevAssistant assistant;
    @Autowired
    private final ChatMemoryProvider memoryProvider;

    private static final AtomicLong turnSeq = new AtomicLong(0);

    public CodingAssistantService(DevAssistant assistant,
                                  ChatMemoryProvider memoryProvider) {
        this.assistant = assistant;
        this.memoryProvider = memoryProvider;
    }

    public String chat(String memoryId, String userMessage) {
        long currentTurn = turnSeq.incrementAndGet();
        MDC.put("aiServiceName","DevAssistant");
        MDC.put("conversationId", memoryId+"Dev");
        MDC.put("turnId", String.valueOf(currentTurn));
        try {
            ChatMemory memory = memoryProvider.get(memoryId);
            int before = memory.messages().size(); // 调用前快照
            System.out.println("用户消息："+userMessage);
//            String answer = assistant.writeUnitTestMessage(memoryId+"Dev", userMessage);
            String answer = assistant.implementMessage(memoryId+"Dev", userMessage);
            // ★ 取本轮新增消息
            List<ChatMessage> newMessages = memory.messages().subList(before, memory.messages().size());

            List<AiMessage> newAiMessages = newMessages.stream()
                    .filter(m -> m instanceof AiMessage)
                    .map(m -> (AiMessage) m)
                    .toList();
            List<ToolExecutionResultMessage> toolResults = newMessages.stream()
                    .filter(m -> m instanceof ToolExecutionResultMessage)
                    .map(m -> (ToolExecutionResultMessage) m)
                    .toList();

            TurnSummaryLogger.summarize(MDC.get("turnId"), newAiMessages, toolResults);
            return answer;
        } finally {
            MDC.remove("conversationId");
            MDC.remove("turnId");
            MDC.remove("aiServiceName");
        }
    }
}
