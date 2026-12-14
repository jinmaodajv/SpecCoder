package com.lxc.speccoder.progress;

/** 单条进度日志。 */
public record LogEntry(long timestamp, String event, String message) {}
