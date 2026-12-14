package com.lxc.speccoder.config;

import com.lxc.speccoder.graph.GraphNodes;
import com.lxc.speccoder.graph.TddNodes;
import com.lxc.speccoder.graph.TddSubGraph;
import com.lxc.speccoder.graph.WorkflowState;
import com.lxc.speccoder.progress.GraphProgress;
import com.lxc.speccoder.result.ChangeClassifyResult;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * 图配置：只负责「父图 + TDD 子图」的拓扑（节点/边/条件边）与 Bean 装配。
 * 节点业务逻辑见 {@link GraphNodes} / {@link TddNodes}，进度推送见 {@link GraphProgress}。
 *
 * <pre>
 * START → 用户输入 → 需求分析(BAService) ──(需要补充 & 轮询<5)→ 提示用户输入 ─┐
 *                                │                                          │
 *                                └──(信息充足)──→ 输出方案(plan) → 接口契约(api) → 数据模型(data_model) → 澄清研讨 → TDD子图 → END
 * </pre>
 */
@Configuration
public class GraphConfig {

    // ---- 节点 ID ----
    private static final String USER_INPUT_NODE = "用户输入";
    private static final String REQUIREMENT_ANALYSIS = "需求分析";
    private static final String PROMPT_USER = "提示用户输入";
    private static final String OUTPUT_SOLUTION = "输出方案";
    private static final String OUTPUT_API = "接口契约";
    private static final String OUTPUT_DATA_MODEL = "数据模型";
    private static final String CHECK_APPENDED_STORY = "检查追加故事";
    private static final String CLARIFICATION = "澄清研讨";
    private static final String TDD_SUBGRAPH = "TDD子图";
    private static final String PROCESS_APPENDED_STORY = "处理追加故事";
    private static final String CHANGE_CLASSIFY = "变更分类";

    /** 检查点保存器：让图支持状态持久化 / 中断恢复。 */
    @Bean
    public MemorySaver checkpointSaver() {
        return new MemorySaver();
    }

    /** TDD 子图（未编译，作为父图的一个子图节点使用）。 */
    @Bean
    public StateGraph<WorkflowState> tddSubGraph(TddNodes nodes, GraphProgress progress) throws GraphStateException {
        return TddSubGraph.build(nodes, progress);
    }

    /** 父图（已编译）：需求澄清 → 输出方案 → 澄清研讨 → TDD 子图。 */
    @Bean
    public CompiledGraph<WorkflowState> parentGraphCompiled(
            GraphNodes nodes,
            GraphProgress progress,
            StateGraph<WorkflowState> tddSubGraph,
            MemorySaver checkpointSaver) throws GraphStateException {

        StateGraph<WorkflowState> graph = new StateGraph<>(WorkflowState.SCHEMA, WorkflowState::new);

        // 节点（业务逻辑委托 GraphNodes，并用 progress 包裹以推送进度）
        graph.addNode(USER_INPUT_NODE, node_async(s -> progress.around(s, "用户输入", nodes::recordUserInput)));
        graph.addNode(REQUIREMENT_ANALYSIS, node_async(s -> progress.around(s, "需求分析", nodes::analyze)));
        graph.addNode(PROMPT_USER, node_async(s -> progress.around(s, "提示用户输入", nodes::promptUser)));
        graph.addNode(OUTPUT_SOLUTION, node_async(s -> progress.around(s, "输出方案", nodes::outputPlan)));
        graph.addNode(OUTPUT_API, node_async(s -> progress.around(s, "接口契约", nodes::outputApi)));
        graph.addNode(OUTPUT_DATA_MODEL, node_async(s -> progress.around(s, "数据模型", nodes::outputDataModel)));
        graph.addNode(CHECK_APPENDED_STORY, node_async(s -> progress.around(s, "检查追加故事", nodes::checkAppendedStory)));
        graph.addNode(CLARIFICATION, node_async(s -> progress.around(s, "澄清研讨", nodes::clarify)));
        graph.addNode(TDD_SUBGRAPH, tddSubGraph);
        graph.addNode(PROCESS_APPENDED_STORY, node_async(s -> progress.around(s, "处理追加故事", nodes::processAppendedStory)));
        graph.addNode(CHANGE_CLASSIFY, node_async(s -> progress.around(s, "变更分类", nodes::changeClassify)));

        // 边
        graph.addEdge(START, USER_INPUT_NODE);
        graph.addEdge(USER_INPUT_NODE, REQUIREMENT_ANALYSIS);

        // 需求分析之后：需要补充信息且未达上限 → 提示用户输入；否则 → 输出方案
        graph.addConditionalEdges(REQUIREMENT_ANALYSIS, edge_async(nodes::routeAfterAnalysis),
                Map.of(GraphNodes.PROMPT, PROMPT_USER, GraphNodes.PROCEED, OUTPUT_SOLUTION));

        // 提示输入 → 需求分析（循环，最多 MAX_CLARIFY_ROUNDS 轮）
        graph.addEdge(PROMPT_USER, REQUIREMENT_ANALYSIS);

        // 方案提出（plan → api → data_model）→ 检查追加故事
        graph.addEdge(OUTPUT_SOLUTION, OUTPUT_API);
        graph.addEdge(OUTPUT_API, OUTPUT_DATA_MODEL);
        graph.addEdge(OUTPUT_DATA_MODEL, CHECK_APPENDED_STORY);

        // 检查追加故事 → 变更分类 或 澄清研讨
        graph.addConditionalEdges(CHECK_APPENDED_STORY,
                edge_async(s -> s.appendStory() ? "change" : "clarification"),
                Map.of("change", CHANGE_CLASSIFY, "clarification", CLARIFICATION));

        // 澄清研讨 → TDD 子图
        graph.addEdge(CLARIFICATION, TDD_SUBGRAPH);

        // TDD 子图 → 处理追加故事
        graph.addEdge(TDD_SUBGRAPH, PROCESS_APPENDED_STORY);

        // 处理追加故事 → 变更分类（还有故事）或 END
        graph.addConditionalEdges(PROCESS_APPENDED_STORY, edge_async(nodes::routeAppendedStory),
                Map.of(GraphNodes.APPENDED, CHANGE_CLASSIFY, GraphNodes.GRAPH_END, END));

        // 变更分类 → 按影响面路由回上游节点
        graph.addConditionalEdges(CHANGE_CLASSIFY, edge_async(nodes::routeChangeScope),
                Map.of(
                        ChangeClassifyResult.ChangeScope.SPEC_ONLY.name(), REQUIREMENT_ANALYSIS,
                        ChangeClassifyResult.ChangeScope.DESIGN_IMPACT.name(), OUTPUT_SOLUTION,
                        ChangeClassifyResult.ChangeScope.TEST_STRATEGY_IMPACT.name(), CLARIFICATION,
                        ChangeClassifyResult.ChangeScope.NEW_FEATURE.name(), REQUIREMENT_ANALYSIS));

        // TDD 子图 + 父图共同构成 ~29 步的循环，放宽默认 25 步的递归上限；并启用检查点
        return graph.compile(CompileConfig.builder()
                .checkpointSaver(checkpointSaver)
                .interruptAfter(PROMPT_USER) // 提示输入之后中断
                .recursionLimit(100)
                .build());
    }
}
