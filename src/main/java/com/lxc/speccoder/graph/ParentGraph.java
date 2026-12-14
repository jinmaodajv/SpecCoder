package com.lxc.speccoder.graph;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphRepresentation;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 父图运行器：注入 {@code GraphConfig} 中构建好的已编译父图 Bean，
 * 对外提供「运行」与「可视化」入口（业务代码只依赖本类，不直接接触 LangGraph4j 类型）。
 */
@Component
public class ParentGraph {

    private final CompiledGraph<WorkflowState> compiledGraph;

    public ParentGraph(CompiledGraph<WorkflowState> parentGraphCompiled) {
        this.compiledGraph = parentGraphCompiled;
    }

    /** 以用户输入运行整个父图（含 TDD 子图），返回最终状态。 */
    public WorkflowState run(String userInput) {
        return compiledGraph.invoke(Map.<String, Object>of(WorkflowState.USER_INPUT, userInput))
                .orElseThrow(() -> new IllegalStateException("图执行未产生结果"));
    }

    /** 输出父图的 Mermaid 表示（便于可视化）。 */
    public String mermaid() {
        return compiledGraph.getGraph(GraphRepresentation.Type.MERMAID).content();
    }
}
