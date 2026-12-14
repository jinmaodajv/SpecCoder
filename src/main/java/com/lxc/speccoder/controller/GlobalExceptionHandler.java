package com.lxc.speccoder.controller;

import com.lxc.speccoder.service.SessionNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * 全局异常兜底：把业务异常映射为合适的 HTTP 状态码与统一 JSON 结构。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(SessionNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, Object> handleSessionNotFound(SessionNotFoundException e) {
        return Map.of("status", 404, "error", e.getMessage());
    }
}
