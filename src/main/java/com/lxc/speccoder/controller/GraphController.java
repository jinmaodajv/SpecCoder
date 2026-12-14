package com.lxc.speccoder.controller;


import com.lxc.speccoder.graph.ParentGraph;
import com.lxc.speccoder.input.UserInput;
import com.lxc.speccoder.progress.LogEntry;
import com.lxc.speccoder.service.GraphService;
import com.lxc.speccoder.token.TokenUsageSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/graph")
@RequiredArgsConstructor
public class GraphController {

    private final GraphService graphService;

    /** 首次访问：异步启动图，立即返回 threadId */
    @PostMapping("/start")
    public StartResponse start(@RequestBody StartRequest request) {
        return graphService.start(request.story());
    }

    /** 后续访问：入队用户故事；若图处于中断状态，Service 会自动触发恢复 */
    @PostMapping("/{threadId}/messages")
    public SubmitResponse submit(@PathVariable String threadId,
                                 @RequestBody SubmitRequest request) {
        var priority = request.priority() == null
                ? UserInput.Priority.NEXT
                : request.priority();
        return graphService.submit(threadId, request.story(), priority);
    }

    /** 查询执行状态与队列积压，供前端轮询 */
    @GetMapping("/{threadId}/status")
    public StatusResponse status(@PathVariable String threadId) {
        return graphService.getStatus(threadId);
    }

    /** SSE 实时进度流：订阅节点的开始/完成/失败与状态变化 */
    @GetMapping("/{threadId}/stream")
    public SseEmitter stream(@PathVariable String threadId) {
        return graphService.stream(threadId);
    }

    /** 会话列表（按最近更新时间倒序） */
    @GetMapping("/sessions")
    public List<SessionInfo> sessions() {
        return graphService.listSessions();
    }

    /** 回放会话历史进度日志 */
    @GetMapping("/{threadId}/log")
    public List<LogEntry> log(@PathVariable String threadId) {
        return graphService.getLog(threadId);
    }

    /** 待处理的追加用户故事列表 */
    @GetMapping("/{threadId}/queue")
    public List<UserInput> queue(@PathVariable String threadId) {
        return graphService.getQueue(threadId);
    }

    /** 某会话的 token 消耗统计 */
    @GetMapping("/{threadId}/tokens")
    public TokenUsageSnapshot tokens(@PathVariable String threadId) {
        return graphService.getTokenUsage(threadId);
    }

    /** 移除某条待处理故事 */
    @DeleteMapping("/{threadId}/messages/{seq}")
    public Map<String, Object> removeMessage(@PathVariable String threadId, @PathVariable long seq) {
        boolean removed = graphService.removeStory(threadId, seq);
        return Map.of("removed", removed, "queueSize", graphService.getQueueSize(threadId));
    }

    @Autowired
    private ParentGraph parentGraph;

    /** 输出父图的 Mermaid 表示。 */
    @GetMapping("/mermaid")
    public String mermaid() {
        System.out.println(parentGraph.mermaid());
        return parentGraph.mermaid();
    }

    public record StartRequest(String story) {}
    public record StartResponse(String threadId, String status) {}
    public record SubmitRequest(String story, UserInput.Priority priority) {}
    public record SubmitResponse(String threadId, long seq, int queueSize, String status) {}
    public record StatusResponse(String threadId, String status, int queueSize, String error) {}
    public record SessionInfo(String threadId, String story, String status, int queueSize, String error, long createdAt, long updatedAt) {}
}


























//package com.lxc.tdd.controller;
//
//import com.lxc.tdd.graph.ParentGraph;
//import com.lxc.tdd.graph.WorkflowState;
//import com.lxc.tdd.input.InputQueue;
//import com.lxc.tdd.input.UserInput;
//import com.lxc.tdd.service.GraphService;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.web.bind.annotation.*;
//
//import java.util.Map;
//
///**
// * 运行「父图 + TDD 子图」的入口。
// */
//@RestController
//public class GraphController {
//
//    @Autowired
//    private ParentGraph parentGraph;
//
//    @Autowired
//    private GraphService graphService;
//
//    private InputQueue redisInputQueue;
//
//    /** 运行完整工作流（需求分析 → 输出方案 → 澄清研讨 → TDD 子图）。 */
//    @GetMapping("/graph/run")
//    public Map<String, Object> run(
//            @RequestParam(value = "message", defaultValue = "开发一个支持多币种换算的计算器") String message) {
//        WorkflowState state = parentGraph.run(message);
//        return Map.of(
//                "requirement", state.requirement(),//需求
//                "solution", state.solution(),//解决方案
//                "clarification", state.clarification(),//澄清
//                "clarifyCount", state.clarifyCount(),//澄清计数
//                "doneCount", state.doneCount(),//完成计数
//                "todoSize", state.todoList().size(),//待完成数量
//                "messages", state.messages()//消息
//        );
//    }
//
//    @GetMapping("/graph")
//    public GraphService.StorySession graph(
//            @RequestParam(value = "sessionId") String sessionId,
//            @RequestParam(value = "story", defaultValue = "开发一个支持多币种换算的计算器") String story
//            ) {
//        return graphService.start(sessionId,story);
//    }
//
//    @GetMapping("/graph1")
//    public GraphService.StorySession graph1(
//            @RequestParam(value = "threadId") String threadId,
//            @RequestParam(value = "story", defaultValue = "开发一个支持多币种换算的计算器") String story
//    ) {
//        System.out.println("threadId: "+threadId+"用户故事: " +story);
//        return graphService.submitStory(threadId,story);
//    }
//
//    /** 输出父图的 Mermaid 表示。 */
//    @GetMapping("/graph/mermaid")
//    public String mermaid() {
//        System.out.println(parentGraph.mermaid());
//        return parentGraph.mermaid();
//    }
//
//
//    @PostMapping("/{threadId}/story")
//    public SubmitResponse submitStory(
//            @PathVariable String threadId,
//            @RequestBody SubmitRequest request) {
//        UserInput.Priority priority = request.priority() == null
//                ? UserInput.Priority.NEXT
//                : request.priority();
//        UserInput saved = redisInputQueue.push(threadId, request.story(), priority);
//        return new SubmitResponse(threadId, saved.seq(), redisInputQueue.size(threadId));
//    }
//
//    public record SubmitRequest(String story, UserInput.Priority priority) {}
//    public record SubmitResponse(String threadId, long seq, int pending) {}
//}
