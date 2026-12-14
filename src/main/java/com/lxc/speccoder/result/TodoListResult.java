package com.lxc.speccoder.result;

import java.io.Serializable;
import java.util.List;

/**
 * TDD 环节的结构化输出：待办列表（每条为一个 todolist 字符串）。
 */
public record TodoListResult(List<String> todos) implements Serializable {

    /** 防御性构造：todos 为 null 时归一化为空列表，避免下游 NPE。 */
    public TodoListResult {
        if (todos == null) todos = List.of();
    }
}
