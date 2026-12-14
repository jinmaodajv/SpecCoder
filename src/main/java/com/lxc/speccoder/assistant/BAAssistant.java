package com.lxc.speccoder.assistant;

import com.lxc.speccoder.result.AnalysisResult;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * 需求分析Agent
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",                   // DeepSeek（OpenAI 兼容，支持 tool-calling）
        streamingChatModel = "openAiStreamingChatModel", //流式调用方式响应
//        chatMemory = "chatMemory"                     //让大模型拥有记忆
        chatMemoryProvider = "chatMemoryProvider",      //会话隔离，持久化也在其中
        tools = "codingTools"
)
public interface BAAssistant {

    @SystemMessage(fromResource = "ba_system.txt")
    AnalysisResult BAMessage(@MemoryId String memoryID, @UserMessage String message);

}
