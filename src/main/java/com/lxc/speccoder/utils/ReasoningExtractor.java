package com.lxc.speccoder.utils;

import dev.langchain4j.data.message.AiMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ReasoningExtractor {

    private static final Logger log = LoggerFactory.getLogger("REASONING");

    public static void logReasoning(AiMessage aiMessage) {
        String reasoning = null;
        if (aiMessage.attributes() != null) {
            Object val = aiMessage.attributes().get("reasoning_content");
            if (val != null) reasoning = val.toString();
        }
        if (reasoning != null && !reasoning.isBlank()) {
            log.info("[REASONING] {}", truncate(reasoning, 300));
        }
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
