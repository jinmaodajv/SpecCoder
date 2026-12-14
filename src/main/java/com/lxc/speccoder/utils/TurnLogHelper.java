package com.lxc.speccoder.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 日志分割线
 */
public class TurnLogHelper {

    private static final Logger log = LoggerFactory.getLogger("LLM_HTTP");

    /**
     * 开始
     */
    public static void logTurnStart(String turnId, String model) {
        log.info("════════ Turn {} REQUEST ({}) ════════", turnId, model);
    }

    /**
     * 结束
     */
    public static void logTurnEnd(String turnId, long elapsedMs) {
        log.info("════════ Turn {} RESPONSE ({}ms) ════════", turnId, elapsedMs);
    }
}