package com.lxc.speccoder.service;

import com.lxc.speccoder.controller.GraphController;
import com.lxc.speccoder.graph.WorkflowState;
import com.lxc.speccoder.input.InputQueue;
import com.lxc.speccoder.input.UserInput;
import com.lxc.speccoder.progress.GraphProgress;
import com.lxc.speccoder.progress.LogEntry;
import com.lxc.speccoder.token.TokenUsageSnapshot;
import com.lxc.speccoder.token.TokenUsageTracker;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.GraphInterruptException;
import org.bsc.langgraph4j.RunnableConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@Service
@RequiredArgsConstructor
public class GraphService {

    private static final Logger log = LoggerFactory.getLogger(GraphService.class);

    /** 终态（COMPLETED / FAILED）会话保留时长：给前端轮询留足窗口后自动回收。 */
    private static final long TERMINAL_TTL_MS = TimeUnit.MINUTES.toMillis(30);
    /** 中断等待用户输入的会话保留时长：超时视为用户放弃。 */
    private static final long INTERRUPTED_TTL_MS = TimeUnit.HOURS.toMillis(2);
    private static final long CLEAN_INTERVAL_MS = TimeUnit.MINUTES.toMillis(1);

    private final CompiledGraph<WorkflowState> graph;
    private final InputQueue inputQueue;
    @Qualifier("graphExecutor")
    private final ExecutorService graphExecutor;
    private final GraphProgress progress;
    private final TokenUsageTracker tokenUsageTracker;

    private final ConcurrentHashMap<String, GraphRun> runs = new ConcurrentHashMap<>();
    private final ScheduledExecutorService cleaner =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "graph-session-cleaner");
                t.setDaemon(true);
                return t;
            });

    @PostConstruct
    void startCleaner() {
        cleaner.scheduleWithFixedDelay(this::cleanupExpired,
                CLEAN_INTERVAL_MS, CLEAN_INTERVAL_MS, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stopCleaner() {
        cleaner.shutdownNow();
    }


    /** 首次访问：生成 threadId，初始故事作为初始状态，异步执行图 */
    public GraphController.StartResponse start(String story) {
        String threadId = "story-" + UUID.randomUUID();

        Map<String, Object> init = new HashMap<>();
        init.put(WorkflowState.USER_INPUT, story);
        init.put(WorkflowState.CLARIFY_COUNT, 0);
        init.put(WorkflowState.THREAD_ID, threadId);
        init.put(WorkflowState.MEMORY_ID, "story");

        GraphRun run = new GraphRun();
        run.story = story;
        runs.put(threadId, run);

        RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
        graphExecutor.submit(() -> runGraph(threadId, config, GraphInput.args(init)));

        return new GraphController.StartResponse(threadId, GraphExecutionStatus.RUNNING.name());
    }

    /** 后续访问：入队；若图处于中断状态，立即触发恢复 */
    public GraphController.SubmitResponse submit(String threadId, String story, UserInput.Priority priority) {
        GraphRun run = requireSession(threadId);

        UserInput pushed = inputQueue.push(threadId, story, priority);

        // 只有“图已中断等待输入”时才触发恢复；RUNNING 时只入队，
        // 图在下一个检查点或结束时自己会看到队列
        if (run.status.compareAndSet(GraphExecutionStatus.INTERRUPTED, GraphExecutionStatus.RUNNING)) {
            RunnableConfig config = RunnableConfig.builder().threadId(threadId).build();
            graphExecutor.submit(() -> resumeGraph(threadId, config));
        }

        return new GraphController.SubmitResponse(
                threadId, pushed.seq(), inputQueue.size(threadId), run.status.get().name());
    }

    public GraphController.StatusResponse getStatus(String threadId) {
        GraphRun run = requireSession(threadId);
        return new GraphController.StatusResponse(
                threadId,
                run.status.get().name(),
                inputQueue.size(threadId),
                run.error);
    }

    /** SSE 订阅：实时推送节点进度与状态变化。 */
    public SseEmitter stream(String threadId) {
        GraphRun run = requireSession(threadId);
        SseEmitter emitter = progress.subscribe(threadId);
        progress.publish(threadId, "status", run.status.get().name());
        return emitter;
    }

    /** 会话列表（按最近更新时间倒序）。 */
    public List<GraphController.SessionInfo> listSessions() {
        return runs.entrySet().stream()
                .map(e -> {
                    GraphRun r = e.getValue();
                    return new GraphController.SessionInfo(
                            e.getKey(),
                            r.story,
                            r.status.get().name(),
                            inputQueue.size(e.getKey()),
                            r.error,
                            r.createdAt,
                            r.lastUpdatedAt);
                })
                .sorted(Comparator.comparingLong(GraphController.SessionInfo::updatedAt).reversed())
                .toList();
    }

    /** 回放某会话的历史进度日志（用于前端刷新/恢复后补日志）。 */
    public List<LogEntry> getLog(String threadId) {
        requireSession(threadId);
        return progress.getLog(threadId);
    }

    /** 列出某会话当前待处理（未消费）的追加故事。 */
    public List<UserInput> getQueue(String threadId) {
        requireSession(threadId);
        return inputQueue.list(threadId);
    }

    /** 移除某会话待处理队列中指定序号的故事。 */
    public boolean removeStory(String threadId, long seq) {
        requireSession(threadId);
        return inputQueue.remove(threadId, seq);
    }

    /** 待处理故事数量。 */
    public int getQueueSize(String threadId) {
        return inputQueue.size(threadId);
    }

    /** 某会话的 token 消耗统计。 */
    public TokenUsageSnapshot getTokenUsage(String threadId) {
        requireSession(threadId);
        return tokenUsageTracker.snapshot(threadId);
    }

    /** 校验会话存在，不存在时抛出 404 语义的异常。 */
    private GraphRun requireSession(String threadId) {
        GraphRun run = runs.get(threadId);
        if (run == null) {
            throw new SessionNotFoundException(threadId);
        }
        return run;
    }

    // ======================= 内部执行 =======================

    private void runGraph(String threadId, RunnableConfig config, GraphInput input) {
        progress.publish(threadId, "status", "RUNNING");
        try {
            graph.invoke(input, config);
            afterInvoke(threadId, config);
        } catch (Exception e) {
            if (isInterrupt(e)) {
                onInterrupted(threadId, config);
            } else {
                onFailed(threadId, e);
            }
        }
    }

    /** 恢复执行：不注入状态，由节点内部主动从 InputQueue 消费 */
    private void resumeGraph(String threadId, RunnableConfig config) {
        try {
            graph.invoke(GraphInput.resume(), config);
            afterInvoke(threadId, config);
        } catch (Exception e) {
            if (isInterrupt(e)) {
                onInterrupted(threadId, config);
            } else {
                onFailed(threadId, e);
            }
        }
    }

    /** 区分“自然结束”与“静态中断（interruptBefore/interruptAfter）” */
    private void afterInvoke(String threadId, RunnableConfig config) {
        try {
            var state = graph.getState(config);
            if (state.nextNodeId() != null) {
                onInterrupted(threadId, config);
            } else {
                GraphRun run = runs.get(threadId);
                if (run != null) {
                    run.status.set(GraphExecutionStatus.COMPLETED);
                    run.touch();
                    progress.publish(threadId, "status", "COMPLETED");
                }
            }
        } catch (Exception e) {
            onFailed(threadId, e);
        }
    }

    /**
     * 图进入中断状态后的统一处理。
     * 关键：如果用户在“图运行期间”已经提交了消息（入队但没触发恢复），
     * 这里主动检查队列，有积压就立即恢复，避免消息滞留到下次用户提交。
     */
    private void onInterrupted(String threadId, RunnableConfig config) {
        GraphRun run = runs.get(threadId);
        if (run == null) {
            return;
        }
        run.status.set(GraphExecutionStatus.INTERRUPTED);
        run.touch();
        progress.publish(threadId, "status", "INTERRUPTED");

        if (inputQueue.hasAny(threadId)
                && run.status.compareAndSet(GraphExecutionStatus.INTERRUPTED, GraphExecutionStatus.RUNNING)) {
            graphExecutor.submit(() -> resumeGraph(threadId, config));
        }
    }

    private void onFailed(String threadId, Exception e) {
        GraphRun run = runs.get(threadId);
        if (run == null) {
            return;
        }
        run.status.set(GraphExecutionStatus.FAILED);
        run.error = String.valueOf(e.getMessage());
        run.touch();
        progress.publish(threadId, "status", "FAILED：" + e.getMessage());
        // 关键：把根因记录出来，否则 ReadTimeoutException 等会被吞掉，外部无法定位
        log.error("图执行失败 threadId={}", threadId, e);
    }

    /** 从异常链中识别 GraphInterruptException */
    private boolean isInterrupt(Throwable e) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof GraphInterruptException) {
                return true;
            }
            t = t.getCause();
        }
        return false;
    }

    /** 定期回收终态 / 长时间中断的会话，避免 runs 无界增长。 */
    private void cleanupExpired() {
        long now = System.currentTimeMillis();
        runs.forEach((threadId, run) -> {
            GraphExecutionStatus status = run.status.get();
            boolean expired = switch (status) {
                case COMPLETED, FAILED -> now - run.lastUpdatedAt > TERMINAL_TTL_MS;
                case INTERRUPTED -> now - run.lastUpdatedAt > INTERRUPTED_TTL_MS;
                default -> false; // RUNNING 不回收
            };
            if (expired) {
                runs.remove(threadId);
                inputQueue.clear(threadId);
                progress.clear(threadId);
                tokenUsageTracker.clear(threadId);
                log.info("回收过期会话 threadId={}, status={}", threadId, status);
            }
        });
    }

    /** 单个会话的运行状态与错误信息。 */
    private static final class GraphRun {
        final AtomicReference<GraphExecutionStatus> status = new AtomicReference<>(GraphExecutionStatus.RUNNING);
        volatile String error;
        volatile String story;
        volatile long createdAt = System.currentTimeMillis();
        volatile long lastUpdatedAt = System.currentTimeMillis();

        void touch() {
            lastUpdatedAt = System.currentTimeMillis();
        }
    }

    /** 图执行状态，用于 submit 时判断是否需要触发恢复 */
    public enum GraphExecutionStatus {
        RUNNING, INTERRUPTED, COMPLETED, FAILED
    }
}
