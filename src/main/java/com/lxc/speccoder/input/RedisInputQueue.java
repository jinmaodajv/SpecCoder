package com.lxc.speccoder.input;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

public class RedisInputQueue implements InputQueue {

    private static final String QUEUE_KEY_PREFIX = "input:queue:";
    private static final String SEQ_KEY = "input:seq";

    // 优先级区间不重叠：NOW [0, 1e13), NEXT [1e13, 2e13), LATER [2e13, +inf)
    private static final long BASE_NOW   = 0L;
    private static final long BASE_NEXT  = 10_000_000_000_000L; // 1e13
    private static final long BASE_LATER = 20_000_000_000_000L; // 2e13

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    // 原子批量弹出：按 score 范围取，再删
    private static final DefaultRedisScript<List> DRAIN_RANGE_SCRIPT;
    static {
        DRAIN_RANGE_SCRIPT = new DefaultRedisScript<>();
        DRAIN_RANGE_SCRIPT.setResultType(List.class);
        DRAIN_RANGE_SCRIPT.setScriptText("""
                local members = redis.call('ZRANGEBYSCORE', KEYS[1], ARGV[1], ARGV[2])
                if #members > 0 then
                    redis.call('ZREM', KEYS[1], unpack(members))
                end
                return members
                """);
    }

    public RedisInputQueue(StringRedisTemplate redis) {
        this.redis = redis;
        this.objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    private String queueKey(String threadId) {
        return QUEUE_KEY_PREFIX + threadId;
    }

    private long baseOf(UserInput.Priority p) {
        return switch (p) {
            case NOW -> BASE_NOW;
            case NEXT -> BASE_NEXT;
            case LATER -> BASE_LATER;
        };
    }

    // ================= 入队 =================

    @Override
    public UserInput push(String threadId, String content, UserInput.Priority priority) {
        long seq = redis.opsForValue().increment(SEQ_KEY); // 全局单调序列
        long score = baseOf(priority) + seq;

        UserInput input = new UserInput(content, priority, seq, Instant.now());
        try {
            redis.opsForZSet().add(queueKey(threadId), objectMapper.writeValueAsString(input), score);
        } catch (Exception e) {
            throw new IllegalStateException("序列化 UserInput 失败", e);
        }
        return input;
    }

    // ================= 非消费窥视 =================

    @Override
    public UserInput peek(String threadId) {
        Set<String> members = redis.opsForZSet().range(queueKey(threadId), 0, 0);
        return members == null || members.isEmpty() ? null : deserialize(members.iterator().next());
    }

    @Override
    public UserInput peek(String threadId, UserInput.Priority priority) {
        long min = baseOf(priority);
        long max = min + 10_000_000_000_000L - 1; // 区间上界
        Set<String> members = redis.opsForZSet().rangeByScore(queueKey(threadId), min, max, 0, 1);
        return members == null || members.isEmpty() ? null : deserialize(members.iterator().next());
    }

    @Override
    public boolean hasNow(String threadId) {
        Long count = redis.opsForZSet().count(queueKey(threadId), BASE_NOW, BASE_NEXT - 1);
        return count != null && count > 0;
    }

    @Override
    public boolean hasAny(String threadId) {
        Long size = redis.opsForZSet().zCard(queueKey(threadId));
        return size != null && size > 0;
    }

    @Override
    public int size(String threadId) {
        Long size = redis.opsForZSet().zCard(queueKey(threadId));
        return size == null ? 0 : size.intValue();
    }

    /** 非消费地列出全部待处理输入（按 score 即优先级 + 序号排序）。 */
    @Override
    public List<UserInput> list(String threadId) {
        Set<String> members = redis.opsForZSet().range(queueKey(threadId), 0, -1);
        if (members == null || members.isEmpty()) {
            return List.of();
        }
        return members.stream().map(this::deserialize).collect(Collectors.toList());
    }

    /** 按序号移除某条待处理输入（序号全局唯一）。 */
    @Override
    public boolean remove(String threadId, long seq) {
        Set<String> members = redis.opsForZSet().range(queueKey(threadId), 0, -1);
        if (members == null || members.isEmpty()) {
            return false;
        }
        for (String member : members) {
            if (deserialize(member).seq() == seq) {
                redis.opsForZSet().remove(queueKey(threadId), member);
                return true;
            }
        }
        return false;
    }

    // ================= 消费 =================

    @Override
    public UserInput consume(String threadId) {
        ZSetOperations.TypedTuple<String> tuple = redis.opsForZSet().popMin(queueKey(threadId));
        return tuple == null ? null : deserialize(tuple.getValue());
    }

    @Override
    public UserInput consume(String threadId, long timeout, TimeUnit unit)
            throws InterruptedException {
        ZSetOperations.TypedTuple<String> tuple =
                redis.opsForZSet().popMin(queueKey(threadId), timeout, unit);
        return tuple == null ? null : deserialize(tuple.getValue());
    }

    // ================= 批量 drain（原子） =================

    @Override
    public List<UserInput> drain(String threadId) {
        // 全部 score 范围：[0, +inf]
        List<String> raw = redis.execute(
                DRAIN_RANGE_SCRIPT,
                List.of(queueKey(threadId)),
                "0", "+inf");
        return deserializeList(raw);
    }

    @Override
    public List<UserInput> drain(String threadId, UserInput.Priority priority) {
        long min = baseOf(priority);
        long max = min + 10_000_000_000_000L - 1;
        List<String> raw = redis.execute(
                DRAIN_RANGE_SCRIPT,
                List.of(queueKey(threadId)),
                String.valueOf(min), String.valueOf(max));
        return deserializeList(raw);
    }

    // ================= 清理 =================

    @Override
    public void clear(String threadId) {
        redis.delete(queueKey(threadId));
    }

    // ================= 辅助 =================

    private UserInput deserialize(String json) {
        try {
            return objectMapper.readValue(json, UserInput.class);
        } catch (Exception e) {
            throw new IllegalStateException("反序列化 UserInput 失败: " + json, e);
        }
    }

    private List<UserInput> deserializeList(List<String> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        return raw.stream().map(this::deserialize).collect(Collectors.toList());
    }
}