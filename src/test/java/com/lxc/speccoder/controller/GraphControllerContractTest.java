package com.lxc.speccoder.controller;

import com.jayway.jsonpath.JsonPath;
import com.lxc.speccoder.input.InputQueue;
import com.lxc.speccoder.input.UserInput;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.RunnableConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
// 关键变化：使用新的 @MockitoBean 注解
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.util.Optional;

import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class GraphControllerContractTest {

    @Autowired
    private MockMvc mockMvc;

//    // 变化：@MockBean → @MockitoBean，深度 stub 的用法保持不变
//    @MockitoBean(answer = Answers.RETURNS_DEEP_STUBS)
//    private CompiledGraph<?> graph;
    // 如果 graph 或 inputQueue 在上下文中不存在，测试将直接失败
    @MockitoBean(enforceOverride = true)
    private CompiledGraph<?> graph;

    // 变化：@MockBean → @MockitoBean
    @MockitoBean(name = "redisInputQueue")
    private InputQueue redisInputQueue;

    // ==================== 测试一：start ====================

    @Test
    @DisplayName("POST /api/graph/start 应立即返回 threadId 和 RUNNING 状态，不阻塞等待图执行")
    void start_shouldReturnThreadIdAndRunningImmediately() throws Exception {
        when(graph.invoke(any(GraphInput.class), any(RunnableConfig.class)))
                .thenReturn(Optional.empty());

        mockMvc.perform(post("/api/graph/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"story": "实现一个二进制转十进制的换算器"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.threadId").value(matchesPattern("^story-.*")))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    // ==================== 测试二：{threadId}/messages ====================

    @Test
    @DisplayName("POST /api/graph/{threadId}/messages 应入队成功并回显 threadId、seq、queueSize")
    void messages_shouldEnqueueAndReturnContract() throws Exception {
        when(graph.invoke(any(GraphInput.class), any(RunnableConfig.class)))
                .thenReturn(Optional.empty());

        MvcResult startResult = mockMvc.perform(post("/api/graph/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"story": "初始用户故事"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        String threadId = JsonPath.read(
                startResult.getResponse().getContentAsString(), "$.threadId");

        UserInput pushed = new UserInput(
                "追加故事", UserInput.Priority.NEXT, 1L, Instant.now());
        when(redisInputQueue.push(eq(threadId), eq("追加故事"), eq(UserInput.Priority.NEXT)))
                .thenReturn(pushed);
        when(redisInputQueue.size(threadId)).thenReturn(1);
        when(redisInputQueue.hasAny(threadId)).thenReturn(false);

        mockMvc.perform(post("/api/graph/{threadId}/messages", threadId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"story": "追加故事", "priority": "NEXT"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.threadId").value(threadId))
                .andExpect(jsonPath("$.seq").value(1))
                .andExpect(jsonPath("$.queueSize").value(1))
                .andExpect(jsonPath("$.status").isString());
    }

    // ==================== 附加：未知 threadId 的边界 ====================

    @Test
    @DisplayName("对未知 threadId 提交消息应返回 404，而非静默入队")
    void messages_unknownThreadId_shouldFail() throws Exception {
        mockMvc.perform(post("/api/graph/{threadId}/messages", "story-not-exist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"story": "任意内容"}
                                """))
                .andExpect(status().isNotFound());
    }

}