package com.lxc.speccoder.token;

/** 单个 Agent 的 token 用量。 */
public record AgentTokenUsage(String agent, long inputTokens, long outputTokens) {}
