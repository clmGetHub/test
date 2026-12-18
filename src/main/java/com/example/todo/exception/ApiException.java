package com.example.todo.exception;

import java.io.Serial;
import org.springframework.http.HttpStatus;

/**
 * 业务异常，携带契约规定的 HTTP 状态码和错误码。
 */
public class ApiException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String NOT_FOUND_MESSAGE = "请求的路径或方法不存在";

    private final HttpStatus status;
    private final ApiErrorCode code;

    public ApiException(HttpStatus status, ApiErrorCode code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public ApiErrorCode getCode() {
        return code;
    }

    public static ApiException invalidJson(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_JSON, message);
    }

    public static ApiException invalidTitle(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_TITLE, message);
    }

    /** DELETE/PATCH 的 id 不是正整数，或不存在对应的待办。 */
    public static ApiException todoNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ApiErrorCode.TODO_NOT_FOUND, "待办不存在");
    }

    /** body 不是字符串也不是 null、去空白后为空、或超过 2000。 */
    public static ApiException invalidBody(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ApiErrorCode.INVALID_BODY, message);
    }

    /** PATCH 请求体里没有 title、body、completed 中的任何一个。 */
    public static ApiException emptyPatch() {
        return new ApiException(HttpStatus.BAD_REQUEST, ApiErrorCode.EMPTY_PATCH, "请求体必须包含 title 或 completed 至少一个");
    }
}
