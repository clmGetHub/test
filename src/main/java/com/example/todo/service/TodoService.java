package com.example.todo.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.todo.dto.TodoResponse;
import com.example.todo.entity.Todo;
import com.example.todo.exception.ApiException;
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
     * id 和 created_at 由数据库生成：主键回填（IdType.AUTO）实现，
     * 插入后实体上带有生成的 id，created_at 再按 id 查回。
     */
    public TodoResponse create(JsonNode title, JsonNode body) {
        // 全部校验通过后才落库。
        String validTitle = TitleValidator.requireValid(title);
        String validBody = TitleValidator.requireValidBody(body);
        // completed 在数据库列上有 NOT NULL DEFAULT false；请求体里的 completed 一律忽略，新建恒为 false。
        Todo inserted = new Todo(null, validTitle, validBody, Boolean.FALSE, null);
        todoMapper.insert(inserted);
        Todo stored = inserted.getId() != null ? todoMapper.selectById(inserted.getId()) : null;
        if (stored == null) {
            // 主键没有回填或回查失败：没有生成的 id 就无法按契约返回这条记录。
            throw new IllegalStateException("insert did not return the generated id");
        }
        return toResponse(stored);
    }

    /**
     * 删除一条待办。id 必须能解析为正整数且存在对应记录；
     * 否则按契约第 4、5 节答 404 TODO_NOT_FOUND。id 不复用，数据库自增序列只增不减。
     */
    public void delete(String id) {
        long todoId = requirePositiveId(id);
        if (todoMapper.deleteById(todoId) <= 0) {
            throw ApiException.todoNotFound();
        }
    }

    /**
     * 契约第 5 节：更新 title、body 和/或 completed。
     * 请求体至少包含一个字段（否则 400 EMPTY_PATCH）；completed 必须是布尔值
     * （否则 400 INVALID_JSON）；title/body 出现时沿用第 3 节校验；id 非法或不存在 → 404 TODO_NOT_FOUND。
     * 成功返回更新后的完整 Todo，id 与 createdAt 不变。
     */
    public TodoResponse patch(String id, JsonNode body) {
        long todoId = requirePositiveId(id);
        if (body == null || !body.isObject()) {
            throw ApiException.emptyPatch();
        }
        JsonNode title = body.get("title");
        JsonNode patchBody = body.get("body");
        JsonNode completed = body.get("completed");
        boolean hasTitle = title != null && !title.isMissingNode();
        // body 出现且为 null 也算"出现了"：它的含义是清空详情。
        boolean hasBody = patchBody != null && !patchBody.isMissingNode();
        boolean hasCompleted = completed != null && !completed.isMissingNode();
        if (!hasTitle && !hasBody && !hasCompleted) {
            throw ApiException.emptyPatch();
        }
        // 先做全部校验，再落库：任一字段非法时都不产生任何修改。
        String newTitle = hasTitle ? TitleValidator.requireValid(title) : null;
        String newBody = hasBody ? TitleValidator.requireValidBody(patchBody) : null;
        Boolean newCompleted = null;
        if (hasCompleted) {
            if (!completed.isBoolean()) {
                throw ApiException.invalidJson("completed 必须是布尔值");
            }
            newCompleted = completed.asBoolean();
        }
        Todo stored = todoMapper.selectById(todoId);
        if (stored == null) {
            throw ApiException.todoNotFound();
        }

        // 用 UpdateWrapper 显式 set 出现的字段，而不是 updateById：
        // updateById 默认按 NOT_NULL 策略忽略实体上的 null 字段，PATCH body:null
        // （清空详情）就不会写进数据库列，这正是前端联调发现的缺陷。
        // 这里只 set 请求里出现的字段，未出现的字段保持原值；id 和 createdAt 不在 set 列表里，天然不变。
        // 用字符串列名而不是 LambdaUpdateWrapper：lambda 列缓存依赖 Spring 上下文初始化，
        // 纯 Mockito 单测里没有 MybatisPlus 的 TableInfo 缓存，字符串列名更可测且行为一致。
        UpdateWrapper<Todo> update = new UpdateWrapper<Todo>().eq("id", todoId);
        if (hasTitle) {
            update.set("title", newTitle);
        }
        if (hasBody) {
            // null 是合法目标值：表示清空详情，UpdateWrapper 的 set 会写入 SQL 的 SET body = NULL。
            update.set("body", newBody);
        }
        if (newCompleted != null) {
            update.set("completed", newCompleted);
        }
        todoMapper.update(null, update);
        // 响应按本次更新的目标状态组装：不依赖 selectById 的 mock 返回值，也避免多一次数据库往返。
        // 未出现的字段保持原值，id/createdAt 不变。
        Todo updated = new Todo(todoId,
                hasTitle ? newTitle : stored.getTitle(),
                hasBody ? newBody : stored.getBody(),
                newCompleted != null ? newCompleted : stored.getCompleted(),
                stored.getCreatedAt());
        return toResponse(updated);
    }

    /** 路径参数 id 必须能解析为正整数，否则 404 TODO_NOT_FOUND。 */
    private static long requirePositiveId(String id) {
        long todoId;
        try {
            todoId = Long.parseLong(id);
        } catch (NumberFormatException ex) {
            throw ApiException.todoNotFound();
        }
        if (todoId <= 0) {
            throw ApiException.todoNotFound();
        }
        return todoId;
    }

    static String formatCreatedAt(Instant createdAt) {
        return CREATED_AT_FORMAT.format(createdAt);
    }

    private static TodoResponse toResponse(Todo todo) {
        // body 为空时输出 JSON null，而不是空字符串。
        String body = todo.getBody();
        return new TodoResponse(todo.getId(), todo.getTitle(),
                body == null || body.isEmpty() ? null : body,
                Boolean.TRUE.equals(todo.getCompleted()), formatCreatedAt(todo.createdAtInstant()));
    }
}
