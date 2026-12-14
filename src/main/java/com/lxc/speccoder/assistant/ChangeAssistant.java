package com.lxc.speccoder.assistant;

import com.lxc.speccoder.result.ChangeClassifyResult;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * 变更分类Agent
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",                   // DeepSeek（OpenAI 兼容，支持 tool-calling）
        streamingChatModel = "openAiStreamingChatModel", //流式调用方式响应
//        chatMemory = "chatMemory"                     //让大模型拥有记忆
        chatMemoryProvider = "chatMemoryProvider",      //会话隔离，持久化也在其中
        tools = "codingTools"
)
public interface ChangeAssistant {

    @SystemMessage(fromResource = "change_system.txt")
//    @UserMessage("实现当前待办任务{{msg}}对应的单元测试。只实现单元测试代码，不用执行。工作目录为：\"D:\\BCData\\java\\tdd\\src\\main\\java\\com\\lxc\\tdd\\tddtest\"")
    ChangeClassifyResult changeClassifyMessage(@MemoryId String memoryID, @UserMessage String message);
}
