package com.example.todo.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * 契约第 1 节的 Todo 响应体，只包含 id、title、completed、createdAt 四个字段。
 */
@JsonPropertyOrder({ "id", "title", "completed", "createdAt" })
public record TodoResponse(long id, String title, boolean completed, String createdAt) {
}
