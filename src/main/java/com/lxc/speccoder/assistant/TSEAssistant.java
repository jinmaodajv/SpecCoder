package com.lxc.speccoder.assistant;

import com.lxc.speccoder.result.DocumentResult;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * 测试Agent：产出测试策略，返回结构化 {@link DocumentResult}。
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",                   // DeepSeek（OpenAI 兼容，支持 tool-calling）
        streamingChatModel = "openAiStreamingChatModel", //流式调用方式响应
        chatMemoryProvider = "chatMemoryProvider",      //会话隔离，持久化也在其中
        tools = "codingTools"
)
public interface TSEAssistant {
    @SystemMessage(fromResource = "tse_system.txt")
    @UserMessage("根据 docs 子目录下的需求规划 docs/spec.md 和方案 docs/plan.md，输出测试策略，用 writeFile 写入 docs/test_strategy.md。")
    DocumentResult TSEMessage(@MemoryId String memoryID);
}
