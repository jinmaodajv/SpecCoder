package com.lxc.speccoder.input;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisInputQueueTest {

    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ZSetOperations<String, String> zset = mock(ZSetOperations.class);
    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private static final String KEY = "input:queue:t1";

    @BeforeEach
    void setUp() {
        when(redis.opsForZSet()).thenReturn(zset);
    }

    private String write(UserInput u) throws Exception {
        return mapper.writeValueAsString(u);
    }

    // ==================== list ====================

    @Test
    void list_按score顺序反序列化返回() throws Exception {
        String j1 = write(new UserInput("故事A", UserInput.Priority.NOW, 1L, Instant.now()));
        String j2 = write(new UserInput("故事B", UserInput.Priority.NEXT, 2L, Instant.now()));
        when(zset.range(KEY, 0L, -1L)).thenReturn(new LinkedHashSet<>(List.of(j1, j2)));

        RedisInputQueue queue = new RedisInputQueue(redis);
        List<UserInput> list = queue.list("t1");

        assertEquals(2, list.size());
        assertEquals("故事A", list.get(0).content());
        assertEquals("故事B", list.get(1).content());
    }

    @Test
    void list_空返回空列表() {
        when(zset.range(KEY, 0L, -1L)).thenReturn(Set.of());

        assertTrue(new RedisInputQueue(redis).list("t1").isEmpty());
    }

    // ==================== remove ====================

    @Test
    void remove_找到并删除返回true() throws Exception {
        String j1 = write(new UserInput("故事A", UserInput.Priority.NOW, 1L, Instant.now()));
        when(zset.range(KEY, 0L, -1L)).thenReturn(new LinkedHashSet<>(List.of(j1)));
        when(zset.remove(KEY, j1)).thenReturn(1L);

        RedisInputQueue queue = new RedisInputQueue(redis);

        assertTrue(queue.remove("t1", 1L));
        verify(zset).remove(KEY, j1);
    }

    @Test
    void remove_找不到返回false() {
        when(zset.range(KEY, 0L, -1L)).thenReturn(Set.of());

        assertFalse(new RedisInputQueue(redis).remove("t1", 99L));
    }
}
