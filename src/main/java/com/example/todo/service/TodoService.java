package com.example.todo.service;

import com.example.todo.dto.TodoResponse;
import com.example.todo.entity.Todo;
import com.example.todo.mapper.TodoMapper;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

/**
 * 待办的业务逻辑：校验 title、新增待办、查询列表、组装响应。
 */
@Service
public class TodoService {

    /**
     * ISO 8601、UTC、固定三位小数。
     * 不用 Instant.toString()：它在毫秒为 0 时会省略小数部分（如 2026-12-17T07:30:00Z）。
     */
    private static final DateTimeFormatter CREATED_AT_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    private final TodoMapper todoMapper;

    public TodoService(TodoMapper todoMapper) {
        this.todoMapper = todoMapper;
    }

    /** 按 id 降序返回全部待办（最新创建的在前）。mapper 返回的顺序就是响应顺序。 */
    public List<TodoResponse> list() {
        return todoMapper.findAllByIdDesc().stream().map(TodoService::toResponse).toList();
    }

    /** 校验 title 并新增一条待办，返回数据库生成的完整记录（含自增 id 和 created_at）。 */
    public TodoResponse create(JsonNode title) {
        String validTitle = TitleValidator.requireValid(title);
        return toResponse(todoMapper.insert(validTitle));
    }

    static String formatCreatedAt(Instant createdAt) {
        return CREATED_AT_FORMAT.format(createdAt);
    }

    private static TodoResponse toResponse(Todo todo) {
        return new TodoResponse(todo.id(), todo.title(), formatCreatedAt(todo.createdAt()));
    }
}
