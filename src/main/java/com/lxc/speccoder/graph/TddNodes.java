package com.lxc.speccoder.graph;

import com.lxc.speccoder.assistant.DevAssistant;
import com.lxc.speccoder.input.InputQueue;
import com.lxc.speccoder.utils.CommandExecutor;
import lombok.RequiredArgsConstructor;
import org.bsc.langgraph4j.GraphInterruptException;
import org.bsc.langgraph4j.RunnableConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TDD 子图各节点的业务逻辑（红-绿-重构循环），从 {@link TddSubGraph} 抽出以便单测。
 */
@Component
@RequiredArgsConstructor
public class TddNodes {

    private static final Logger log = LoggerFactory.getLogger(TddNodes.class);

    // ---- 条件边路由值（与 TddSubGraph 的条件边映射共享契约）----
    public static final String MORE = "more";                  // 还有任务
    public static final String DONE = "done";                  // 全部完成
    public static final String EXPECTED_FAIL = "expectedFail"; // 预期失败
    public static final String UNEXPECTED_PASS = "unexpectedPass";// 意外通过
    public static final String UNIT_TEST = "unitTest";//还需重新编写单元测试
    public static final String PASS = "pass";
    public static final String FAIL = "fail";
    public static final String REFACTOR_NEEDED = "refactor";   // 需要重构
    public static final String NEXT_TASK = "next";             // 进入下一个任务
    public static final Integer MAX_UNEXPECTED_PASS_RETRIES = 2; //最大意外通过数

    /** 演示用固定待办列表。 */
    private static final List<String> DEMO_TASKS = List.of(
            "设计并实现核心业务接口",
            "实现边界条件与异常处理"
    );

    private final DevAssistant devAssistant;
    private final InputQueue inputQueue;

    // ============================== 节点 ==============================

    /** 输出Todolist：初始化待办（首次），并选出当前要处理的任务。 */
    public Map<String, Object> outputTodoList(WorkflowState s) throws GraphInterruptException {
        List<String> todo = s.todoList();
        Map<String, Object> result = new LinkedHashMap<>();
        if (todo.isEmpty()) {
            todo = new ArrayList<>(DEMO_TASKS);
            result.put(WorkflowState.TODO_LIST, todo);
        }
        int done = s.doneCount();
        boolean hasNext = done < todo.size();
        String current = hasNext ? todo.get(done) : "";
        result.put(WorkflowState.CURRENT_TASK, current);
        result.put(WorkflowState.REFACTOR_PASSED, false);

        // 存在紧急用户输入时，抛中断信号交回父图处理
        if (inputQueue.hasNow(s.threadId())) {
            throw new GraphInterruptException(
                    RunnableConfig.builder().threadId(s.threadId()).build(),
                    "存在紧急用户输入，需父图处理");
        }

        String msg = hasNext
                ? "【输出Todolist】共 " + todo.size() + " 项，处理第 " + (done + 1) + " 项：" + current
                : "【输出Todolist】全部 " + done + " 项任务已完成";
        result.put(WorkflowState.MESSAGES, List.of(msg));
        return result;
    }

    /** 编写单元测试：DEV Agent 写出测试代码并返回测试执行命令。 */
    public Map<String, Object> writeUnitTest(WorkflowState s) {
        try {
            String task = s.currentTask();
            MDC.put("aiServiceName", "DEVAssistant-Graph");
            MDC.put("conversationId", "story-dev");
            String command = devAssistant.writeUnitTestMessage(s.memoryId() + "-dev", task);
            String test = "黑盒单元测试（针对「" + task + "」）：\n"
                    + "  1) 合法输入 → 断言输出满足契约；\n"
                    + "  2) 边界输入 → 断言行为符合预期；\n"
                    + "  3) 非法输入 → 断言抛出约定异常。";
            return Map.of(
                    WorkflowState.UNIT_TEST, test,
                    WorkflowState.EXECUTOR_COMMAND, command,
                    WorkflowState.MESSAGES, List.of("【编写单元测试】" + task + "（黑盒，仅依据契约）"));
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    /** 执行测试：此时尚无实现，测试应当失败（预期失败）。 */
    public Map<String, Object> executeTest(WorkflowState s) {
        String testResult = "PASS";
        try {
            testResult = CommandExecutor.run(
                    List.of("cmd.exe", "/c", s.executorCommand()), null, Duration.ofMinutes(2)).isSuccess()
                    ? "PASS" : "FAIL";
        } catch (Exception e) {
            log.warn("执行测试命令异常", e);
        }
        return Map.of(
                WorkflowState.TEST_RESULT, testResult,
                WorkflowState.MESSAGES, List.of("【执行测试】—— 无实现，预期失败，实际执行结果：" + testResult));
    }

    public Map<String, Object> handleUnexpectedPass(WorkflowState s) {
        int attempt = s.unexpectedPassCount() + 1;

        if (attempt >= MAX_UNEXPECTED_PASS_RETRIES) {   // 比如 2 次
            // 策略 B：接受绿测试，标记当前用例完成，推进到下一项
            return Map.of(
                    WorkflowState.UNEXPECTED_PASS_COUNT, 0,//重置意外通过计数
                    WorkflowState.MESSAGES,
                    List.of("【TDD】用例 " + s.currentTask() + " 首次执行即通过，"
                            + "判定为已被现有实现覆盖，接受并推进")
            );
        }

        // 策略 C：第一次意外绿，要求重写测试
        return Map.of(
                WorkflowState.UNEXPECTED_PASS_COUNT, attempt,
                WorkflowState.MESSAGES,
                List.of("【TDD】用例首次执行即通过，要求设计一个当前实现无法满足的更严格测试")
        );
    }

    /** 编码实现：编写使测试用例通过的最小实现。 */
    public Map<String, Object> implement(WorkflowState s) {
        try {
            String task = s.currentTask();
            MDC.put("aiServiceName", "DEVAssistant-Graph");
            MDC.put("conversationId", "story-dev");
            String code = "实现任务「" + task + "」的最小代码，使其通过单元测试";
            devAssistant.implementMessage(s.memoryId() + "-dev", code);
            return Map.of(
                    WorkflowState.IMPLEMENTATION, code,
                    WorkflowState.MESSAGES, List.of("【编码实现】编写代码使测试通过：" + task));
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    /** 运行测试：实现完成后测试应当通过。 */
    public Map<String, Object> runTest(WorkflowState s) {
        String testResult = "FAIL";
        try {
            testResult = CommandExecutor.run(
                    List.of("cmd.exe", "/c", s.executorCommand()), null, Duration.ofMinutes(2)).isSuccess()
                    ? "PASS" : "FAIL";
        } catch (Exception e) {
            log.warn("运行测试命令异常", e);
        }
        return Map.of(
                WorkflowState.TEST_RESULT, testResult,
                WorkflowState.MESSAGES, List.of("【运行测试】—— 已实现，预期成功，实际执行结果：" + testResult));
    }

    /** 重构：需要则回到编码实现，不需要则标记任务完成、进入下一个 Todolist 项。 */
    public Map<String, Object> refactor(WorkflowState s) {
        try {
            MDC.put("aiServiceName", "DEVAssistant-Graph");
            MDC.put("conversationId", "story-dev");

            boolean needRefactor = !s.refactorPassed();
            Map<String, Object> result = new LinkedHashMap<>();
            if (needRefactor) {
                devAssistant.implementMessage(s.memoryId() + "-dev", "重构既有代码：消除重复、改善结构");
                result.put(WorkflowState.REFACTOR_PASSED, true);
                result.put(WorkflowState.NEED_REFACTOR, true);
                result.put(WorkflowState.MESSAGES,
                        List.of("【重构】判断需要重构：消除重复、改善结构 → 返回编码实现"));
            } else {
                result.put(WorkflowState.NEED_REFACTOR, false);
                result.put(WorkflowState.DONE_COUNT, 1); // 累加：标记当前任务完成
                result.put(WorkflowState.MESSAGES,
                        List.of("【重构】无需进一步重构，任务「" + s.currentTask() + "」完成"));
            }
            return result;
        } finally {
            MDC.remove("aiServiceName");
            MDC.remove("conversationId");
        }
    }

    // ============================== 条件边 ==============================

    public String routeAfterTodoList(WorkflowState s) {
        return s.doneCount() < s.todoList().size() ? MORE : DONE;
    }

    public String routeAfterExecuteTest(WorkflowState s) {
//        if ("FAIL".equals(s.testResult())) {
//            return EXPECTED_FAIL;      // 正常红，进入编码实现
//        }
//        // 绿了：区分“首次执行就绿”和“实现后变绿”
//        if (s.implementationAttempted()) {
//            return REFACTOR_NEEDED;    // 正常绿，进入重构
//        }
//        return UNEXPECTED_PASS;        // 意外绿，需要策略
        return "FAIL".equals(s.testResult()) ? EXPECTED_FAIL : UNEXPECTED_PASS;
    }

    public String routeAfterUnitTest(WorkflowState s){
        return s.unexpectedPassCount() == 0 ? REFACTOR_NEEDED : UNIT_TEST;
    }

    public String routeAfterRunTest(WorkflowState s) {
        return "PASS".equals(s.testResult()) ? PASS : FAIL;
    }

    public String routeAfterRefactor(WorkflowState s) {
        return s.needRefactor() ? REFACTOR_NEEDED : NEXT_TASK;
    }
}
