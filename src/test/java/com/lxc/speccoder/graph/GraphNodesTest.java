package com.lxc.speccoder.graph;

import com.lxc.speccoder.result.AnalysisResult;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GraphNodesTest {

    @Test
    void 需要补充且未达上限_应路由到提示输入() {
        GraphNodes nodes = new GraphNodes(null, null, null, null, null, null);
        assertEquals(GraphNodes.PROMPT, nodes.routeAfterAnalysis(state(true, 0)));
    }

    @Test
    void 信息充足_应路由到输出方案() {
        GraphNodes nodes = new GraphNodes(null, null, null, null, null, null);
        assertEquals(GraphNodes.PROCEED, nodes.routeAfterAnalysis(state(false, 0)));
    }

    @Test
    void 达到轮询上限_即使需要补充也应路由到输出方案() {
        GraphNodes nodes = new GraphNodes(null, null, null, null, null, null);
        assertEquals(GraphNodes.PROCEED, nodes.routeAfterAnalysis(state(true, GraphNodes.MAX_CLARIFY_ROUNDS)));
    }

    @Test
    void 分析结论为null时应归一化为空串() {
        assertEquals("", new AnalysisResult(false, null, null).analysis());
    }

    private static WorkflowState state(boolean needMore, int count) {
        Map<String, Object> data = new HashMap<>();
        data.put(WorkflowState.NEED_MORE_INFO, needMore);
        data.put(WorkflowState.CLARIFY_COUNT, count);
        return new WorkflowState(data);
    }
}
