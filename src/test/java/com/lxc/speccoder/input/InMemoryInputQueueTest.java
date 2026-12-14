package com.lxc.speccoder.input;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryInputQueueTest {

    private final InMemoryInputQueue queue = new InMemoryInputQueue();

    // ==================== list ====================

    @Test
    void list_按优先级再按序号排序() {
        queue.push("t1", "low", UserInput.Priority.LATER);
        queue.push("t1", "urgent", UserInput.Priority.NOW);
        queue.push("t1", "mid", UserInput.Priority.NEXT);

        List<UserInput> list = queue.list("t1");

        assertEquals(3, list.size());
        assertEquals("urgent", list.get(0).content());
        assertEquals("mid", list.get(1).content());
        assertEquals("low", list.get(2).content());
    }

    @Test
    void list_同优先级按入队先后排序() {
        queue.push("t1", "first", UserInput.Priority.NEXT);
        queue.push("t1", "second", UserInput.Priority.NEXT);

        List<UserInput> list = queue.list("t1");

        assertEquals("first", list.get(0).content());
        assertEquals("second", list.get(1).content());
    }

    @Test
    void list_空队列返回空列表() {
        assertTrue(queue.list("t1").isEmpty());
    }

    // ==================== remove ====================

    @Test
    void remove_按序号移除并返回true() {
        UserInput u = queue.push("t1", "story", UserInput.Priority.NEXT);

        assertTrue(queue.remove("t1", u.seq()));
        assertTrue(queue.list("t1").isEmpty());
    }

    @Test
    void remove_序号不存在返回false且不影响队列() {
        queue.push("t1", "story", UserInput.Priority.NEXT);

        assertFalse(queue.remove("t1", 999L));
        assertEquals(1, queue.size("t1"));
    }

    @Test
    void remove_同序号只移除一条() {
        queue.push("t1", "a", UserInput.Priority.NEXT);
        queue.push("t1", "b", UserInput.Priority.NEXT);

        assertTrue(queue.remove("t1", 1L));

        assertEquals(1, queue.size("t1"));
        assertEquals("b", queue.list("t1").get(0).content());
    }
}
