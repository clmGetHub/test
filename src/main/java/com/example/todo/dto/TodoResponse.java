package com.example.todo.dto;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * 契约第 1 节的 Todo 响应体，只包含 id、title、body、completed、createdAt 五个字段。
 * body 为空时必须是 JSON null（不是省略，也不是空字符串）。
 */
@JsonPropertyOrder({ "id", "title", "body", "completed", "createdAt" })
public record TodoResponse(long id, String title, String body, boolean completed, String createdAt) {
}
