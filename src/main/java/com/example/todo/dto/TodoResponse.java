package com.example.todo.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * 契约第 1 节的 Todo 响应体，只包含 id、title、createdAt 三个字段。
 */
@JsonPropertyOrder({ "id", "title", "createdAt" })
public record TodoResponse(long id, String title, String createdAt) {
}
