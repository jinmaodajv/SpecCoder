package com.lxc.speccoder.input;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class InMemoryInputQueue implements InputQueue {

    private final ConcurrentHashMap<String, PriorityBlockingQueue<UserInput>> channels =
            new ConcurrentHashMap<>();
    private final AtomicLong seqGen = new AtomicLong();

    private PriorityBlockingQueue<UserInput> channel(String threadId) {
        return channels.computeIfAbsent(threadId, k -> new PriorityBlockingQueue<>());
    }

    /** 入队：接口调用，立即返回 */
    @Override
    public UserInput push(String threadId, String content, UserInput.Priority priority) {
        UserInput input = new UserInput(
                content, priority, seqGen.incrementAndGet(), Instant.now());
        channel(threadId).offer(input);
        return input;
    }

    /** 非阻塞窥视队首（不消费），无输入返回 null */
    @Override
    public UserInput peek(String threadId) {
        return channel(threadId).peek();
    }

    /** 窥视指定优先级的队首，无匹配返回 null */
    @Override
    public UserInput peek(String threadId, UserInput.Priority priority) {
        return channel(threadId).stream()
                .filter(u -> u.priority() == priority)
                .min(UserInput::compareTo)
                .orElse(null);
    }

    /** 非阻塞消费队首，无输入返回 null */
    @Override
    public UserInput consume(String threadId) {
        return channel(threadId).poll();
    }

    /** 阻塞消费队首，超时返回 null。适合需要"等一会儿"的节点 */
    @Override
    public UserInput consume(String threadId, long timeout, TimeUnit unit)
            throws InterruptedException {
        return channel(threadId).poll(timeout, unit);
    }

    /** 一次性取走全部待处理输入（非阻塞），队空返回空列表 */
    @Override
    public List<UserInput> drain(String threadId) {
        PriorityBlockingQueue<UserInput> q = channel(threadId);
        List<UserInput> result = new ArrayList<>();
        UserInput u;
        while ((u = q.poll()) != null) {
            result.add(u);
        }
        return result;
    }

    /** 只取走指定优先级的全部输入，其余保留 */
    @Override
    public List<UserInput> drain(String threadId, UserInput.Priority priority) {
        PriorityBlockingQueue<UserInput> q = channel(threadId);
        List<UserInput> result = new ArrayList<>();
        List<UserInput> keep = new ArrayList<>();
        UserInput u;
        while ((u = q.poll()) != null) {
            if (u.priority() == priority) {
                result.add(u);
            } else {
                keep.add(u);
            }
        }
        q.addAll(keep);   // 放回未匹配的
        return result;
    }

    /** 是否存在紧急输入（供子图判断是否要抛中断） */
    @Override
    public boolean hasNow(String threadId) {
        return peek(threadId, UserInput.Priority.NOW) != null;
    }

    /** 是否存在任意待处理输入 */
    @Override
    public boolean hasAny(String threadId) {
        return !channel(threadId).isEmpty();
    }

    @Override
    public int size(String threadId) {
        return channel(threadId).size();
    }

    /** 非消费地列出全部待处理输入（按优先级 + 序号排序）。 */
    @Override
    public List<UserInput> list(String threadId) {
        return channel(threadId).stream().sorted().toList();
    }

    /** 按序号移除某条待处理输入。 */
    @Override
    public boolean remove(String threadId, long seq) {
        return channel(threadId).removeIf(u -> u.seq() == seq);
    }

    /** 会话结束时清理，避免内存泄漏 */
    @Override
    public void clear(String threadId) {
        channels.remove(threadId);
    }
}