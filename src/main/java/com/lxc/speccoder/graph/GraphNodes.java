package com.lxc.speccoder.graph;

import com.lxc.speccoder.assistant.BAAssistant;
import com.lxc.speccoder.assistant.ChangeAssistant;
import com.lxc.speccoder.assistant.SEAssistant;
import com.lxc.speccoder.assistant.TDDAssistant;
import com.lxc.speccoder.assistant.TSEAssistant;
import com.lxc.speccoder.input.InputQueue;
import com.lxc.speccoder.result.AnalysisResult;
import com.lxc.speccoder.result.DocumentResult;
import com.lxc.speccoder.result.TodoListResult;
import com.lxc.speccoder.utils.OutlineTool;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * 父图各节点的业务逻辑（不含 TDD 子图，子图在 {@link TddSubGraph}）。
 *
 * <p>从 {@code GraphConfig} 中抽出，职责单一：节点只做「状态转换 + 调用一个 AI 服务」，
 * 图的拓扑（节点/边/条件边）仍由 {@code GraphConfig} 负责。这样节点逻辑可以脱离
 * Spring 容器单独做单元测试（例如 {@code routeAfterAnalysis} 等条件边路由）。
 */
@Component
@RequiredArgsConstructor
public class GraphNodes {

    // ---- 条件边路由值（与 GraphConfig 的条件边映射共享契约）----
    public static final String PROMPT = "prompt";
    public static final String PROCEED = "proceed";
    public static final String APPENDED = "appended";
    public static final String GRAPH_END = "end";

    /** 补充信息最多轮询次数（安全上限）。 */
    public static final int MAX_CLARIFY_ROUNDS = 5;

    private final BAAssistant baAssistant;
    private final SEAssistant seAssistant;
    private final TSEAssistant tseAssistant;
    private final TDDAssistant tddAssistant;
    private final ChangeAssistant changeAssistant;
    private final InputQueue inputQueue;

    // ============================== 节点 ==============================

    public Map<String, Object> recordUserInput(WorkflowState s) {
        return Map.of(WorkflowState.MESSAGES, List.of("【用户输入】" + s.userInput()));
    }

    /** 需求分析：调用 BAService（需求分析 Agent，非流式）。 */
    public Map<String, Object> analyze(WorkflowState s) {
        try {
            MDC.put("aiServiceName", "BAAssistant-Graph");
            MDC.put("conversationId", "story-ba");
            AnalysisResult result = baAssistant.BAMessage(s.memoryId() + "-ba", s.userInput());

            Map<String, Object> update = new HashMap<>();
            update.put(WorkflowState.REQUIREMENT, result.analysis()); // 需求分析结论
            update.put(WorkflowState.NEED_MORE_INFO, result.needClarify()); // 是否需要用户补充信息
            update.put(WorkflowState.MESSAGES, List.of(
                    "【需求分析】" + result.analysis()
                            + (result.needClarify() ? "（信息不足，需补充）" : "")));

            if (result.needClarify() && result.clarifyContent() != null) {
                update.put(WorkflowState.CLARIFY_CONTENT, result.clarifyContent());
            }
            return update;
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    /** 提示用户输入：轮询计数 +1，并补充一轮用户信息后回到需求分析。 */
    public Map<String, Object> promptUser(WorkflowState s) {
        int round = s.clarifyCount() + 1;
        String supplement = "第 " + round + " 轮补充：明确验收标准与边界条件";
        return Map.of(
                WorkflowState.CLARIFY_COUNT, 1, // 累加
                WorkflowState.MESSAGES, List.of("【提示用户输入】" + supplement));
    }

    /** 方案提出（步骤1）：产出技术方案 plan.md。 */
    public Map<String, Object> outputPlan(WorkflowState s) {
        String instruction = "请根据需求分析结论生成技术方案，并用 writeFile 写入 docs/plan.md。\n"
                + "docs/plan.md 需包含：方案概述、系统架构、模块划分与职责、技术选型与理由、非功能设计、风险与权衡。\n\n"
                + "需求分析结论：\n" + s.requirement();
        return seNode(s, "输出方案", instruction, seAssistant::planMessage);
    }

    /** 方案提出（步骤2）：产出接口契约 api.md。 */
    public Map<String, Object> outputApi(WorkflowState s) {
        String instruction = "请基于 docs/spec.md 与已生成的 docs/plan.md，生成接口契约 docs/api.md。\n"
                + "docs/api.md 需包含：统一响应结构、接口清单表格、每个接口的请求/响应示例与状态码说明。\n"
                + "用 writeFile 写入 docs/api.md。";
        return seNode(s, "接口契约", instruction, seAssistant::apiMessage);
    }

    /** 方案提出（步骤3）：产出数据模型 data_model.md。 */
    public Map<String, Object> outputDataModel(WorkflowState s) {
        String instruction = "请基于 docs/spec.md 与已生成的 docs/plan.md，生成数据模型 docs/data_model.md。\n"
                + "docs/data_model.md 需包含：实体字段表、关系说明、索引与约束、枚举与状态流转。\n"
                + "用 writeFile 写入 docs/data_model.md。";
        return seNode(s, "数据模型", instruction, seAssistant::dataModelMessage);
    }

    /** SE 三步骤公共包装：统一 MDC 与状态更新，把「一步生成多份文档」拆成多次轻量调用以规避读超时。 */
    private Map<String, Object> seNode(WorkflowState s, String label, String instruction,
                                       BiFunction<String, String, DocumentResult> call) {
        try {
            MDC.put("aiServiceName", "SEAssistant-Graph");
            MDC.put("conversationId", "story-se");
            DocumentResult r = call.apply(s.memoryId() + "-se", instruction);
            return Map.of(
                    WorkflowState.SOLUTION, r.filePath(),
                    WorkflowState.MESSAGES, List.of("【" + label + "】" + r.filePath() + "｜" + r.summary()));
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    /** 检查追加用户故事节点。 */
    public Map<String, Object> checkAppendedStory(WorkflowState s) {
        boolean hasPending = inputQueue.hasAny(s.threadId());
        if(hasPending){
            return Map.of(WorkflowState.APPENDED_STORY, true,
                    WorkflowState.USER_INPUT,inputQueue.consume(s.threadId()).content());
        }
        return Map.of(WorkflowState.APPENDED_STORY, false);
    }

    /** 澄清研讨：产出测试策略与 TDD Todolist。 */
    public Map<String, Object> clarify(WorkflowState s) {
        String discussion = "澄清研讨结论：方案无重大分歧，边界已澄清，可进入 TDD 子图。";
        try {
            MDC.put("aiServiceName", "TSEAssistant-Graph");
            MDC.put("conversationId", "story-tse");
            tseAssistant.TSEMessage(s.memoryId() + "-tse"); // 产出测试策略
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
        try {
            MDC.put("aiServiceName", "TDDAssistant-Graph");
            MDC.put("conversationId", "story-tdd");
            TodoListResult todoResult = tddAssistant.TDDMessage(s.memoryId() + "-tdd"); // 产出 todolist
            return Map.of(
                    WorkflowState.CLARIFICATION, discussion,
                    WorkflowState.TODO_LIST, todoResult.todos(),
                    WorkflowState.MESSAGES, List.of("【澄清研讨】" + discussion));
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    /** 处理子图抛上来的追加用户故事：真正消费队列。 */
    public Map<String, Object> processAppendedStory(WorkflowState s) {
        var pending = inputQueue.consume(s.threadId());
        if (pending == null) { // 队列空了
            return Map.of(WorkflowState.APPENDED_STORY, false);
        }
        return Map.of(
                WorkflowState.APPENDED_STORY, true,
                WorkflowState.USER_INPUT, pending.content(),
                WorkflowState.MESSAGES, List.of("【用户追加】" + pending.content()));
    }

    /** 变更分类：对新追加故事做影响面判定。 */
    public Map<String, Object> changeClassify(WorkflowState s) {
        try {
            MDC.put("aiServiceName", "ChangeAssistant-Graph");
            MDC.put("conversationId", "story-change");
            String story = s.userInput();

            String outlineText = OutlineTool.outlineAll(Path.of(System.getProperty("user.dir"), "docs"));

            String userMessage = """
            新追加的用户故事：
            %s

            当前文档大纲：
            %s
            """.formatted(story, outlineText);

            var assistant = changeAssistant.changeClassifyMessage(s.memoryId() + "-change", userMessage);

            return Map.of(
                    WorkflowState.CHANGE_SCOPE, assistant.scope(),
                    WorkflowState.AFFECTED_ANCHORS, assistant.affectedAnchors());
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    // ============================== 条件边 ==============================

    public String routeAfterAnalysis(WorkflowState s) {
        return (s.needMoreInfo() && s.clarifyCount() < MAX_CLARIFY_ROUNDS) ? PROMPT : PROCEED;
    }

    public String routeAppendedStory(WorkflowState s) {
        return s.appendStory() ? APPENDED : GRAPH_END;
    }

    public String routeChangeScope(WorkflowState s) {
        return s.changeScope().name();
    }


}
