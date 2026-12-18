package com.example.todo.controller;

import com.example.todo.common.ApiJson;
import com.example.todo.exception.ApiErrorCode;
import com.example.todo.exception.ApiException;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 把控制器里抛出的异常统一转换成契约第 4 节的错误格式。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public void handleApiException(ApiException ex, HttpServletResponse response) {
        ApiJson.respondError(response, ex.getStatus(), ex.getCode(), ex.getMessage());
    }

    @ExceptionHandler({ NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class })
    public void handleNotFound(Exception ex, HttpServletResponse response) {
        // 契约：路径或请求方法不匹配都答 404 NOT_FOUND，而不是 405。
        ApiJson.respondError(response, HttpStatus.NOT_FOUND, ApiErrorCode.NOT_FOUND, ApiException.NOT_FOUND_MESSAGE);
    }

    @ExceptionHandler(Exception.class)
    public void handleUnexpected(Exception ex, HttpServletResponse response) {
        log.error("处理请求时发生未预期的异常", ex);
        ApiJson.respondError(response, HttpStatus.INTERNAL_SERVER_ERROR, ApiErrorCode.INTERNAL_ERROR, "服务器内部错误");
    }
}
