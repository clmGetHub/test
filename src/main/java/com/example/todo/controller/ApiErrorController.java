package com.example.todo.controller;

import com.example.todo.common.ApiJson;
import com.example.todo.exception.ApiErrorCode;
import com.example.todo.exception.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 接管容器的错误转发（/error），保证到达这里的错误也用契约第 4 节的格式应答。
 * <p>
 * 控制器内的异常由 {@link GlobalExceptionHandler} 处理；这里覆盖的是容器层面的错误，
 * 比如请求在进入 DispatcherServlet 之前就失败的情况。存在这个 Bean 时，
 * Spring Boot 不再注册默认的 BasicErrorController。
 */
@RestController
public class ApiErrorController implements ErrorController {

    private static final String ERROR_STATUS_CODE = "jakarta.servlet.error.status_code";

    @RequestMapping("${server.error.path:${error.path:/error}}")
    public void error(HttpServletRequest request, HttpServletResponse response) {
        Object status = request.getAttribute(ERROR_STATUS_CODE);
        if (!(status instanceof Integer statusCode)) {
            // 客户端直接请求 /error：这个路径不属于任何接口。
            notFound(response);
            return;
        }
        if (statusCode == HttpStatus.NOT_FOUND.value() || statusCode == HttpStatus.METHOD_NOT_ALLOWED.value()) {
            notFound(response);
            return;
        }
        if (statusCode == HttpStatus.BAD_REQUEST.value()
                || statusCode == HttpStatus.UNSUPPORTED_MEDIA_TYPE.value()) {
            ApiJson.respondError(response, HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_JSON, "请求体不是合法的 JSON");
            return;
        }
        // 契约没有为其他状态码定义错误码，保留原状态码并使用兜底的 INTERNAL_ERROR。
        ApiJson.respondError(response, HttpStatusCode.valueOf(statusCode), ApiErrorCode.INTERNAL_ERROR, "服务器内部错误");
    }

    private static void notFound(HttpServletResponse response) {
        ApiJson.respondError(response, HttpStatus.NOT_FOUND, ApiErrorCode.NOT_FOUND, ApiException.NOT_FOUND_MESSAGE);
    }
}
