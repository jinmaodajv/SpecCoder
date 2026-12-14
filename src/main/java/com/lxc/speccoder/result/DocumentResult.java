package com.lxc.speccoder.result;

import java.io.Serializable;

/**
 * 产出文档类 Agent（系统设计 / 测试策略）的结构化输出：
 * 表示「用 writeFile 写入了哪个文件 + 一句话摘要」。
 */
public record DocumentResult(String filePath, String summary) implements Serializable {

    /** 防御性构造：字段为 null 时归一化为空串，避免下游 NPE。 */
    public DocumentResult {
        if (filePath == null) filePath = "";
        if (summary == null) summary = "";
    }
}
