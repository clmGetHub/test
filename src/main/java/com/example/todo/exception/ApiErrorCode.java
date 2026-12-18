package com.example.todo.exception;

/**
 * 契约第 5 节规定的错误码，程序判断只依据错误码。
 */
public enum ApiErrorCode {

    INVALID_JSON,
    INVALID_TITLE,
    INVALID_BODY,
    EMPTY_PATCH,
    NOT_FOUND,
    TODO_NOT_FOUND,
    INTERNAL_ERROR
}
