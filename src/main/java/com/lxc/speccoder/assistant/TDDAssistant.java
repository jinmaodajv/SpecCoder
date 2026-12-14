package com.lxc.speccoder.assistant;

import com.lxc.speccoder.result.TodoListResult;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * 开发Agent（TDD Todolist 生成），返回结构化 {@link TodoListResult}。
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",                   // DeepSeek（OpenAI 兼容，支持 tool-calling）
        streamingChatModel = "openAiStreamingChatModel", //流式调用方式响应
        chatMemoryProvider = "chatMemoryProvider",      //会话隔离，持久化也在其中
        tools = "codingTools"
)
public interface TDDAssistant {

    @SystemMessage(fromResource = "tdd_system.txt")
    @UserMessage("根据测试策略test_strategy.md，生成todolist.md")
    TodoListResult TDDMessage(@MemoryId String memoryID);
}
