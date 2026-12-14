package com.lxc.speccoder.graph;

import com.lxc.speccoder.input.InputQueue;
import org.bsc.langgraph4j.GraphInterruptException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TddNodesTest {

    private final InputQueue inputQueue = mock(InputQueue.class);

    // ==================== 条件边路由（纯逻辑） ====================

    @Test
    void 还有未完成任务_应路由到继续任务() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.MORE, nodes.routeAfterTodoList(state(
                WorkflowState.TODO_LIST, List.of("a", "b"),
                WorkflowState.DONE_COUNT, 0)));
    }

    @Test
    void 全部任务完成_应路由到结束() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.DONE, nodes.routeAfterTodoList(state(
                WorkflowState.TODO_LIST, List.of("a", "b"),
                WorkflowState.DONE_COUNT, 2)));
    }

    @Test
    void 执行测试失败_应路由到预期失败() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.EXPECTED_FAIL, nodes.routeAfterExecuteTest(state(
                WorkflowState.TEST_RESULT, "FAIL")));
    }

    @Test
    void 执行测试意外通过_应路由回编写单元测试() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.UNEXPECTED_PASS, nodes.routeAfterExecuteTest(state(
                WorkflowState.TEST_RESULT, "PASS")));
    }

    @Test
    void 运行测试通过_应路由到重构() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.PASS, nodes.routeAfterRunTest(state(
                WorkflowState.TEST_RESULT, "PASS")));
    }

    @Test
    void 运行测试失败_应路由回编码实现() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.FAIL, nodes.routeAfterRunTest(state(
                WorkflowState.TEST_RESULT, "FAIL")));
    }

    @Test
    void 需要重构_应路由回编码实现() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.REFACTOR_NEEDED, nodes.routeAfterRefactor(state(
                WorkflowState.NEED_REFACTOR, true)));
    }

    @Test
    void 无需重构_应路由到下一任务() {
        TddNodes nodes = new TddNodes(null, null);
        assertEquals(TddNodes.NEXT_TASK, nodes.routeAfterRefactor(state(
                WorkflowState.NEED_REFACTOR, false)));
    }

    // ==================== 输出 Todolist ====================

    @Test
    void 待办为空_应初始化默认任务并选中第一项() throws GraphInterruptException {
        when(inputQueue.hasNow(anyString())).thenReturn(false);
        TddNodes nodes = new TddNodes(null, inputQueue);

        Map<String, Object> out = nodes.outputTodoList(state(
                WorkflowState.THREAD_ID, "story-test"));

        assertEquals(
                List.of("设计并实现核心业务接口", "实现边界条件与异常处理"),
                out.get(WorkflowState.TODO_LIST));
        assertEquals("设计并实现核心业务接口", out.get(WorkflowState.CURRENT_TASK));
        assertEquals(Boolean.FALSE, out.get(WorkflowState.REFACTOR_PASSED));
    }

    @Test
    void 存在紧急输入_应抛出中断() {
        when(inputQueue.hasNow(anyString())).thenReturn(true);
        TddNodes nodes = new TddNodes(null, inputQueue);

        assertThrows(GraphInterruptException.class,
                () -> nodes.outputTodoList(state(WorkflowState.THREAD_ID, "story-test")));
    }

    // ==================== 辅助 ====================

    /** 以 (key, value) 成对参数构造一个 WorkflowState。 */
    private static WorkflowState state(Object... kv) {
        Map<String, Object> data = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            data.put((String) kv[i], kv[i + 1]);
        }
        return new WorkflowState(data);
    }
}
