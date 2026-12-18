package com.example.todo.dto;

import com.example.todo.exception.ApiErrorCode;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * 契约第 4 节规定的错误响应体：{"error":{"code":"...","message":"..."}}。
 */
public record ApiErrorResponse(ApiError error) {

    public static ApiErrorResponse of(ApiErrorCode code, String message) {
        return new ApiErrorResponse(new ApiError(code.name(), message));
    }

    @JsonPropertyOrder({ "code", "message" })
    public record ApiError(String code, String message) {
    }
}
