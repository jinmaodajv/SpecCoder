package com.lxc.speccoder.progress;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lxc.speccoder.graph.WorkflowState;
import org.bsc.langgraph4j.GraphInterruptException;
import org.bsc.langgraph4j.action.NodeAction;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

/**
 * 图执行进度中心：维护每个 threadId 的 SSE 订阅，并把进度日志持久化到文件。
 *
 * <p>日志采用 JSONL 格式落盘到 {@code logs/progress/<threadId>.jsonl}（每行一条
 * {@link LogEntry}），服务重启后仍可通过 {@link #getLog} 回放。
 * {@link #publish} 同时「写文件 + 广播 SSE 订阅者」；{@link #around} 包装节点执行前后发进度。
 */
@Component
public class GraphProgress {

    private static final long EMITTER_TIMEOUT_MS = TimeUnit.HOURS.toMillis(2);
    /** 回放时最多返回最近多少条，避免文件过大时一次性读出全部。 */
    private static final int MAX_LOG_ENTRIES = 1000;

    private final ObjectMapper objectMapper;
    private final Path logDir;
    private final ConcurrentHashMap<String, Object> fileLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public GraphProgress(ObjectMapper objectMapper,
                         @Value("${graph-progress.log-dir:logs/progress}") String logDirPath) {
        this.objectMapper = objectMapper;
        this.logDir = Path.of(System.getProperty("user.dir")).resolve(logDirPath).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.logDir);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建进度日志目录: " + this.logDir, e);
        }
        cleanupStaleLogFiles();
    }

    /** 订阅某个会话的进度流。 */
    public SseEmitter subscribe(String threadId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        emitter.onCompletion(() -> unsubscribe(threadId, emitter));
        emitter.onTimeout(() -> unsubscribe(threadId, emitter));
        emitter.onError(e -> unsubscribe(threadId, emitter));

        subscribers.computeIfAbsent(threadId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        send(emitter, threadId, "connected", threadId);
        return emitter;
    }

    /** 推送事件：写入文件日志 + 广播 SSE 订阅者。 */
    public void publish(String threadId, String event, String message) {
        appendLog(threadId, event, message);
        var list = subscribers.get(threadId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            send(emitter, threadId, event, message);
        }
    }

    /** 回放某会话的历史日志（时间正序，最多最近 MAX_LOG_ENTRIES 条）。 */
    public List<LogEntry> getLog(String threadId) {
        synchronized (lockOf(threadId)) {
            Path file = logFile(threadId);
            if (!Files.exists(file)) {
                return List.of();
            }
            try {
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                int from = Math.max(0, lines.size() - MAX_LOG_ENTRIES);
                List<LogEntry> entries = new ArrayList<>(lines.size() - from);
                for (int i = from; i < lines.size(); i++) {
                    String line = lines.get(i).strip();
                    if (line.isEmpty()) {
                        continue;
                    }
                    entries.add(objectMapper.readValue(line, LogEntry.class));
                }
                return entries;
            } catch (IOException e) {
                return List.of();
            }
        }
    }

    /** 会话回收时清理订阅与日志文件。 */
    public void clear(String threadId) {
        synchronized (lockOf(threadId)) {
            var list = subscribers.remove(threadId);
            if (list != null) {
                for (SseEmitter emitter : list) {
                    try {
                        emitter.complete();
                    } catch (Exception ignored) {
                    }
                }
            }
            try {
                Files.deleteIfExists(logFile(threadId));
            } catch (IOException ignored) {
            }
            fileLocks.remove(threadId);
        }
    }

    /**
     * 包装节点执行：进入/完成/失败时各推一次进度。
     * 使用 {@link NodeAction}（apply 声明 throws Exception）以兼容会抛
     * {@link GraphInterruptException}（受检异常）的子图节点。
     */
    public Map<String, Object> around(WorkflowState s, String node, NodeAction<WorkflowState> fn) throws Exception {
        MDC.put("threadId", s.threadId());
        try {
            publish(s.threadId(), "node", "▶ " + node);
            Map<String, Object> result = fn.apply(s);
            publish(s.threadId(), "node", "✔ " + node);
            return result;
        } catch (GraphInterruptException e) {
            // 中断是正常的暂停语义，不是失败
            publish(s.threadId(), "node", "⏸ " + node + "（中断）");
            throw e;
        } catch (Exception e) {
            publish(s.threadId(), "node", "✖ " + node + "：" + e.getMessage());
            throw e;
        } finally {
            MDC.remove("threadId");
        }
    }

    // ==================== 文件日志 ====================

    private void appendLog(String threadId, String event, String message) {
        synchronized (lockOf(threadId)) {
            try {
                String line = objectMapper.writeValueAsString(
                        new LogEntry(System.currentTimeMillis(), event, message))
                        + System.lineSeparator();
                Files.writeString(logFile(threadId), line, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                // 日志写失败不应影响主流程，仅输出便于排查
                System.err.println("[GraphProgress] 写入进度日志失败: " + e.getMessage());
            }
        }
    }

    private Object lockOf(String threadId) {
        return fileLocks.computeIfAbsent(threadId, k -> new Object());
    }

    private Path logFile(String threadId) {
        // threadId 形如 "story-<uuid>"，直接做文件名安全；兜底替换掉其它字符防路径穿越
        String safe = threadId.replaceAll("[^a-zA-Z0-9._-]", "_");
        return logDir.resolve(safe + ".jsonl");
    }

    /** 启动时清理超过 7 天的遗留日志文件（防止服务重启后孤儿文件无限堆积）。 */
    private void cleanupStaleLogFiles() {
        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7);
        try (var stream = Files.list(logDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".jsonl"))
                    .forEach(p -> {
                        try {
                            if (Files.getLastModifiedTime(p).toMillis() < cutoff) {
                                Files.deleteIfExists(p);
                            }
                        } catch (IOException ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    // ==================== SSE ====================

    private void send(SseEmitter emitter, String threadId, String event, String data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException | IllegalStateException e) {
            // 客户端断开或超时，移除该订阅
            unsubscribe(threadId, emitter);
        }
    }

    private void unsubscribe(String threadId, SseEmitter emitter) {
        var list = subscribers.get(threadId);
        if (list == null) {
            return;
        }
        list.remove(emitter);
        if (list.isEmpty()) {
            subscribers.remove(threadId);
        }
    }
}
