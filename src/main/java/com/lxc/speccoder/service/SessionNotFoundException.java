package com.lxc.speccoder.service;

/**
 * 会话（threadId）不存在时抛出，由全局异常处理器映射为 404。
 */
public class SessionNotFoundException extends RuntimeException {
    public SessionNotFoundException(String threadId) {
        super("会话不存在: " + threadId);
    }
}
