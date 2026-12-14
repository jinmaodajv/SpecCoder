package com.lxc.speccoder.graph;

import com.lxc.speccoder.progress.GraphProgress;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;

import java.util.Map;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * TDD（测试驱动开发）子图的拓扑构建，节点业务逻辑见 {@link TddNodes}。
 *
 * <pre>
 * START → 输出Todolist ──(还有任务)──→ 编写单元测试 → 执行测试
 *              ↑                          ↑              │
 *              │                          │        (预期失败→编码实现 / 意外成功→编写单元测试)
 *              │                          │              ↓
 *              │                     (无需重构)      编码实现 → 运行测试
 *              │                          ↑              │
 *              └──────────────────────────┘        (通过→重构 / 失败→编码实现)
 *                                  重构 ←────────────────┘
 *        (需要重构 → 编码实现；不需要 → 输出Todolist)
 * </pre>
 *
 * <p>子图与父图共享同一个 {@link WorkflowState}，因此作为父图的一个节点时，
 * 状态可以无缝流转。
 */
public final class TddSubGraph {

    // ---- 节点 ID ----
    public static final String OUTPUT_TODO_LIST = "输出Todolist";
    public static final String WRITE_UNIT_TEST = "编写单元测试";
    public static final String EXECUTE_TEST = "执行测试";
    public static final String HANDLE_UNEXPECTED_PASS = "处理意外通过";
    public static final String IMPLEMENT = "编码实现";
    public static final String RUN_TEST = "运行测试";
    public static final String REFACTOR = "重构";

    private TddSubGraph() {
    }

    public static StateGraph<WorkflowState> build(TddNodes nodes, GraphProgress progress) throws GraphStateException {
        StateGraph<WorkflowState> graph = new StateGraph<>(WorkflowState.SCHEMA, WorkflowState::new);

        graph.addNode(OUTPUT_TODO_LIST, node_async(s -> progress.around(s, "TDD-输出Todolist", nodes::outputTodoList)));
        graph.addNode(WRITE_UNIT_TEST, node_async(s -> progress.around(s, "TDD-编写单元测试", nodes::writeUnitTest)));
        graph.addNode(EXECUTE_TEST, node_async(s -> progress.around(s, "TDD-执行测试-红", nodes::executeTest)));
        graph.addNode(HANDLE_UNEXPECTED_PASS, node_async(s -> progress.around(s, "TDD-处理意外通过", nodes::handleUnexpectedPass)));
        graph.addNode(IMPLEMENT, node_async(s -> progress.around(s, "TDD-编码实现", nodes::implement)));
        graph.addNode(RUN_TEST, node_async(s -> progress.around(s, "TDD-运行测试-绿", nodes::runTest)));
        graph.addNode(REFACTOR, node_async(s -> progress.around(s, "TDD-重构", nodes::refactor)));

        // 入口
        graph.addEdge(START, OUTPUT_TODO_LIST);

        // 输出Todolist 之后：还有任务 → 编写单元测试；全部完成 → 结束
        graph.addConditionalEdges(OUTPUT_TODO_LIST, edge_async(nodes::routeAfterTodoList),
                Map.of(TddNodes.MORE, WRITE_UNIT_TEST, TddNodes.DONE, END));

        graph.addEdge(WRITE_UNIT_TEST, EXECUTE_TEST);

        // 执行测试 之后：预期失败 → 编码实现；意外成功 → 继续编写单元测试
        graph.addConditionalEdges(EXECUTE_TEST, edge_async(nodes::routeAfterExecuteTest),
                Map.of(
                        TddNodes.EXPECTED_FAIL, IMPLEMENT,
                        TddNodes.UNEXPECTED_PASS, HANDLE_UNEXPECTED_PASS
                ));

        // 意外成功策略
        graph.addConditionalEdges(HANDLE_UNEXPECTED_PASS,edge_async(nodes::routeAfterUnitTest),
                Map.of(
                        TddNodes.REFACTOR_NEEDED,REFACTOR,
                        TddNodes.UNIT_TEST,WRITE_UNIT_TEST
                ));


        graph.addEdge(IMPLEMENT, RUN_TEST);

        // 运行测试 之后：通过 → 重构；失败 → 回到编码实现
        graph.addConditionalEdges(RUN_TEST, edge_async(nodes::routeAfterRunTest),
                Map.of(TddNodes.PASS, REFACTOR, TddNodes.FAIL, IMPLEMENT));

        // 重构 之后：需要重构 → 编码实现；不需要 → 输出Todolist（处理下一任务）
        graph.addConditionalEdges(REFACTOR, edge_async(nodes::routeAfterRefactor),
                Map.of(TddNodes.REFACTOR_NEEDED, IMPLEMENT, TddNodes.NEXT_TASK, OUTPUT_TODO_LIST));

        return graph;
    }
}
