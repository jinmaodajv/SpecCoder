package com.lxc.speccoder.result;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.io.Serializable;
import java.util.List;

/**
 * CHANGE_CLASSIFY 节点的结构化输出。
 * 由 LangChain4j AiServices 根据字段自动生成 JSON Schema 并反序列化。
 */
public record ChangeClassifyResult(
        ChangeScope scope,
        List<Anchor> affectedAnchors,
        String reasoning
) implements Serializable {

    /** 文件中需要修改的定位点：文件名 + 标题锚点 */
    public record Anchor(String file, String anchor) implements Serializable {}

    /** 影响范围分类，从上游到下游排列 */
    public enum ChangeScope {
        SPEC_ONLY,
        DESIGN_IMPACT,
        TEST_STRATEGY_IMPACT,
        NEW_FEATURE;

        /** LLM 可能输出大小写不一致或带空格，这里做容错 */
        @JsonCreator
        public static ChangeScope fromString(String raw) {
            if (raw == null) {
                return SPEC_ONLY; // 兜底：无法判断时按最小影响处理
            }
            String normalized = raw.strip().toUpperCase().replace(' ', '_');
            for (ChangeScope s : values()) {
                if (s.name().equals(normalized)) {
                    return s;
                }
            }
            return SPEC_ONLY;
        }
    }

    /** 防御性构造：anchors 为 null 时归一化为空列表，避免下游 NPE */
    public ChangeClassifyResult {
        if (affectedAnchors == null) {
            affectedAnchors = List.of();
        }
        if (reasoning == null) {
            reasoning = "";
        }
        if (scope == null) {
            scope = ChangeScope.SPEC_ONLY;
        }
    }
}