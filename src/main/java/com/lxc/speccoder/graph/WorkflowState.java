package com.lxc.speccoder.graph;

import com.lxc.speccoder.result.ChangeClassifyResult;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 父图与 TDD 子图共享的状态（LangGraph4j 中状态图共享同一个 State 类型）。
 *
 * <p>通道语义：
 * <ul>
 *   <li>{@code appender / appenderWithDuplicate}：把新值追加到列表；</li>
 *   <li>{@code base(reducer)}：用自定义 reducer 合并新旧值（此处用于计数累加）；</li>
 *   <li>{@code bare()}：后写入覆盖前值（last-value-wins）。</li>
 * </ul>
 */
public class WorkflowState extends AgentState {

    // ---- 通用 ----
    public static final String MESSAGES = "messages"; // List<String>，运行日志
    public static final String THREAD_ID = "threadId"; //线程ID
    public static final String MEMORY_ID = "memoryId"; //memoryId
    public static final String APPENDED_STORY = "appendStory"; //追加故事

    // ---- 父图 ----
    public static final String USER_INPUT = "userInput";       // 用户原始输入
    public static final String REQUIREMENT = "requirement";     // 需求分析结论
    public static final String NEED_MORE_INFO = "needMoreInfo"; // 是否需要用户补充信息
    public static final String CLARIFY_CONTENT = "clarifyContent"; //澄清内容
    public static final String CLARIFY_COUNT = "clarifyCount";  // 已轮询次数（累加）
    public static final String SOLUTION = "solution";           // 输出方案
    public static final String CLARIFICATION = "clarification"; // 澄清研讨结论
    public static final String CHANGE_SCOPE = "changeScope"; // 变更范围
    public static final String AFFECTED_ANCHORS = "affectedAnchors"; //受影响的锚点

    // ---- TDD 子图 ----
    public static final String TODO_LIST = "todoList";           // 待办列表
    public static final String EXECUTOR_COMMAND = "executorCommand";// 测试执行命令
    public static final String DONE_COUNT = "doneCount";         // 已完成任务数（累加）
    public static final String CURRENT_TASK = "currentTask";     // 当前任务
    public static final String UNIT_TEST = "unitTest";           // 编写的单元测试
    public static final String TEST_RESULT = "testResult";       // 测试结果 PASS / FAIL
    public static final String UNEXPECTED_PASS_COUNT = "unexpectedPassCount"; //意外通过数
    public static final String IMPLEMENTATION = "implementation"; // 编码实现
    public static final String REFACTOR_PASSED = "refactorPassed"; // 当前任务是否已重构过一轮
    public static final String NEED_REFACTOR = "needRefactor";    // 是否需要重构

    /** 状态模式：定义每个键的通道与合并方式。 */
    public static final Map<String, Channel<?>> SCHEMA = buildSchema();

    private static Map<String, Channel<?>> buildSchema() {
        Map<String, Channel<?>> schema = new LinkedHashMap<>();

        // 列表追加通道
        schema.put(MESSAGES, Channels.<String>appenderWithDuplicate(ArrayList::new));
        schema.put(TODO_LIST, Channels.<String>appender(ArrayList::new));

        // 计数累加通道
        schema.put(CLARIFY_COUNT, Channels.base((Integer a, Integer b) -> a == null ? b : a + b));
        schema.put(DONE_COUNT, Channels.base((Integer a, Integer b) -> a == null ? b : a + b));

        // 覆盖通道（字符串）
        schema.put(THREAD_ID, Channels.<String>bare());
        schema.put(MEMORY_ID, Channels.<String>bare());
        schema.put(EXECUTOR_COMMAND, Channels.<String>bare());
        schema.put(USER_INPUT, Channels.<String>bare());
        schema.put(REQUIREMENT, Channels.<String>bare());
        schema.put(SOLUTION, Channels.<String>bare());
        schema.put(CLARIFY_CONTENT, Channels.<String>bare());
        schema.put(CLARIFICATION, Channels.<String>bare());
        schema.put(CURRENT_TASK, Channels.<String>bare());
        schema.put(UNIT_TEST, Channels.<String>bare());
        schema.put(TEST_RESULT, Channels.<String>bare());
        schema.put(IMPLEMENTATION, Channels.<String>bare());

        // 覆盖通道（Integer）
        schema.put(UNEXPECTED_PASS_COUNT,Channels.<Integer>bare());

        // 覆盖通道（枚举）
        schema.put(CHANGE_SCOPE, Channels.<ChangeClassifyResult.ChangeScope>bare());

        // 覆盖通道（List）
        schema.put(AFFECTED_ANCHORS,Channels.<List<ChangeClassifyResult.Anchor>>bare());

        // 覆盖通道（布尔）
        schema.put(APPENDED_STORY, Channels.<Boolean>bare());
        schema.put(NEED_MORE_INFO, Channels.<Boolean>bare());
        schema.put(REFACTOR_PASSED, Channels.<Boolean>bare());
        schema.put(NEED_REFACTOR, Channels.<Boolean>bare());

        return schema;
    }

    public WorkflowState(Map<String, Object> initData) {
        super(initData);
    }

    // ---- 通用访问器 ----
    public List<String> messages() {
        return this.<List<String>>value(MESSAGES).orElseGet(ArrayList::new);
    }

    public boolean appendStory() {
        return this.<Boolean>value(APPENDED_STORY).orElse(false);
    }

    public String memoryId() {
        return this.<String>value(MEMORY_ID).orElse("");
    }

    public String threadId() {
        return this.<String>value(THREAD_ID).orElse("");
    }


    // ---- 父图访问器 ----
    public String userInput() {
        return this.<String>value(USER_INPUT).orElse("");
    }

    public String requirement() {
        return this.<String>value(REQUIREMENT).orElse("");
    }

    public String clarifyContent() {
        return this.<String>value(CLARIFY_CONTENT).orElse("");
    }

    public boolean needMoreInfo() {
        return this.<Boolean>value(NEED_MORE_INFO).orElse(false);
    }

    public int clarifyCount() {
        return this.<Integer>value(CLARIFY_COUNT).orElse(0);
    }

    public String solution() {
        return this.<String>value(SOLUTION).orElse("");
    }

    public String clarification() {
        return this.<String>value(CLARIFICATION).orElse("");
    }

    public ChangeClassifyResult.ChangeScope changeScope() {
        return this.<ChangeClassifyResult.ChangeScope>value(CHANGE_SCOPE).orElse(ChangeClassifyResult.ChangeScope.SPEC_ONLY);
    }

    public List<ChangeClassifyResult.Anchor> affectedAnchors(){
        // 假设 value 是泛型方法，正确写法是：
        return this.<List<ChangeClassifyResult.Anchor>>value(AFFECTED_ANCHORS).orElseGet(List::of);
    }

    // ---- TDD 子图访问器 ----
    public List<String> todoList() {
        return this.<List<String>>value(TODO_LIST).orElseGet(ArrayList::new);
    }

    public int doneCount() {
        return this.<Integer>value(DONE_COUNT).orElse(0);
    }

    public String executorCommand() {
        return this.<String>value(EXECUTOR_COMMAND).orElse("");
    }

    public String currentTask() {
        return this.<String>value(CURRENT_TASK).orElse("");
    }

    public String unitTest() {
        return this.<String>value(UNIT_TEST).orElse("");
    }

    public String testResult() {
        return this.<String>value(TEST_RESULT).orElse("");
    }

    public String implementation() {
        return this.<String>value(IMPLEMENTATION).orElse("");
    }

    public int unexpectedPassCount() {
        return this.<Integer>value(UNEXPECTED_PASS_COUNT).orElse(0);
    }

    public boolean refactorPassed() {
        return this.<Boolean>value(REFACTOR_PASSED).orElse(false);
    }

    public boolean needRefactor() {
        return this.<Boolean>value(NEED_REFACTOR).orElse(false);
    }
}
