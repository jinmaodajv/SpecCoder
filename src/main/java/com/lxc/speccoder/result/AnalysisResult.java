package com.lxc.speccoder.result;

import java.io.Serializable;

/**
 * 需求分析节点的结构化输出。
 * 由 LangChain4j AiServices 根据字段自动生成 JSON Schema 并反序列化。
 */
public record AnalysisResult(
        boolean needClarify,
        String clarifyContent,
        String analysis
) implements Serializable {

    /** 防御性构造：analysis 为 null 时归一化为空串，避免下游 NPE。 */
    public AnalysisResult {
        if (analysis == null) {
            analysis = "";
        }
    }
}
