package com.lxc.speccoder.aop;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Aspect
@Component
public class ToolLogAspect {

    private static final Logger log = LoggerFactory.getLogger("TOOL");

    // turnId -> 已出现的工具签名
    private final Map<String, Set<String>> turnCallSignatures =
            new ConcurrentHashMap<>();

    @Around("execution(* com.lxc.speccoder.tools.CodingTools.*(..))")
    public Object logTool(ProceedingJoinPoint pjp) throws Throwable {
        String turnId = MDC.get("turnId");
        String name = pjp.getSignature().getName();
        String args = Arrays.toString(pjp.getArgs());
        String signature = name + "(" + args + ")";

        if (turnId != null) {
            Set<String> seen = turnCallSignatures
                    .computeIfAbsent(turnId, k -> ConcurrentHashMap.newKeySet());
            if (!seen.add(signature)) {
                log.warn("[TOOL_WARN] duplicate call in turn={}: {}", turnId, signature);
            }
        }

        long start = System.currentTimeMillis();
        try {
            Object result = pjp.proceed();
            log.info("[TOOL] name={} args={} elapsed={}ms resultSize={}",
                    name, args, System.currentTimeMillis() - start,
                    result != null ? String.valueOf(result).length() : 0);
            return result;
        } catch (Throwable t) {
            log.error("[TOOL] name={} args={} elapsed={}ms error={}",
                    name, args, System.currentTimeMillis() - start, t.getMessage());
            throw t;
        }
    }

    // 会话结束后清理，避免内存泄漏
    public void clearTurn(String turnId) {
        turnCallSignatures.remove(turnId);
    }
}