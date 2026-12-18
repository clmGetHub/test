package com.example.todo.exception;

/**
 * 契约第 4 节规定的错误码。取值只来自这四个，程序判断只依据错误码。
 */
public enum ApiErrorCode {

    INVALID_JSON,
    INVALID_TITLE,
    NOT_FOUND,
    INTERNAL_ERROR
}
