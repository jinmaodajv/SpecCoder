package com.lxc.speccoder.assistant;

import com.lxc.speccoder.result.DocumentResult;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

/**
 * 系统设计Agent（方案提出）。
 *
 * <p>原「一次调用产出 plan.md + api.md + data_model.md」拆成三步轻量调用，
 * 每步只生成一份文档，避免单次 LLM 生成量过大导致读超时。
 * 三步均返回结构化 {@link DocumentResult}。
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",                   // DeepSeek（OpenAI 兼容，支持 tool-calling）
        streamingChatModel = "openAiStreamingChatModel", //流式调用方式响应
        chatMemoryProvider = "chatMemoryProvider",      //会话隔离，持久化也在其中
        tools = "codingTools"
)
public interface SEAssistant {

    /** 步骤1：产出技术方案 plan.md。 */
    @SystemMessage(fromResource = "se_design_system.txt")
    DocumentResult planMessage(@MemoryId String memoryID, @UserMessage String message);

    /** 步骤2：产出接口契约 api.md。 */
    @SystemMessage(fromResource = "se_design_system.txt")
    DocumentResult apiMessage(@MemoryId String memoryID, @UserMessage String message);

    /** 步骤3：产出数据模型 data_model.md。 */
    @SystemMessage(fromResource = "se_design_system.txt")
    DocumentResult dataModelMessage(@MemoryId String memoryID, @UserMessage String message);
}
