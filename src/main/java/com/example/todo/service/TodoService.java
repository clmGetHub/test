package com.example.todo.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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

    /** 按 id 降序返回全部待办（最新创建的在前）。 */
    public List<TodoResponse> list() {
        LambdaQueryWrapper<Todo> query = new LambdaQueryWrapper<Todo>().orderByDesc(Todo::getId);
        return todoMapper.selectList(query).stream().map(TodoService::toResponse).toList();
    }

    /**
     * 校验 title 并新增一条待办。
     * id 和 created_at 由数据库生成：INSERT...RETURNING 的语义由 MyBatis-Plus 的
     * 主键回填（IdType.AUTO）实现，插入后实体上带有生成的 id，created_at 再按 id 查回。
     */
    public TodoResponse create(JsonNode title) {
        String validTitle = TitleValidator.requireValid(title);
        Todo inserted = new Todo(null, validTitle, null);
        todoMapper.insert(inserted);
        Todo stored = inserted.getId() != null ? todoMapper.selectById(inserted.getId()) : null;
        if (stored == null) {
            // 主键没有回填或回查失败：没有生成的 id 就无法按契约返回这条记录。
            throw new IllegalStateException("insert did not return the generated id");
        }
        return toResponse(stored);
    }

    static String formatCreatedAt(Instant createdAt) {
        return CREATED_AT_FORMAT.format(createdAt);
    }

    private static TodoResponse toResponse(Todo todo) {
        return new TodoResponse(todo.getId(), todo.getTitle(), formatCreatedAt(todo.createdAtInstant()));
    }
}
