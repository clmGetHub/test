package com.example.todo.entity;

import java.time.Instant;

/**
 * 一条待办。createdAt 已截断到毫秒。
 */
public record Todo(long id, String title, Instant createdAt) {
}
