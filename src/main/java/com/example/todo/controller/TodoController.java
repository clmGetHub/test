package com.example.todo.controller;

import com.example.todo.common.ApiJson;
import com.example.todo.dto.TodoResponse;
import com.example.todo.exception.ApiException;
import com.example.todo.service.TodoService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * 待办清单的接口：查询列表、新增一条、删除一条、更新一条。
 * 只做 HTTP 映射、参数解析和状态码；校验与业务逻辑在 {@link TodoService}。
 */
@RestController
@RequestMapping("/api/todos")
public class TodoController {

    private final TodoService todoService;

    public TodoController(TodoService todoService) {
        this.todoService = todoService;
    }

    @GetMapping
    public void list(HttpServletResponse response) {
        ApiJson.respond(response, HttpStatus.OK, ApiJson.write(todoService.list()));
    }

    /**
     * 契约第 5 节：更新一条待办。与 POST 相同，直接读原始请求体，
     * 以便分别答 EMPTY_PATCH / INVALID_JSON / INVALID_TITLE / TODO_NOT_FOUND。
     */
    @PatchMapping("/{id}")
    public void patch(@PathVariable("id") String id, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        requireJsonContentType(request.getContentType());
        JsonNode body = ApiJson.parse(request.getInputStream().readAllBytes());
        TodoResponse todo = todoService.patch(id, body);
        ApiJson.respond(response, HttpStatus.OK, ApiJson.write(todo));
    }

    /**
     * 这里直接读取原始请求体，而不是用 @RequestBody：请求体类型、JSON 是否合法、
     * title 是否合法，三种情况要分别答 INVALID_JSON 和 INVALID_TITLE，
     * 交给框架转换会得到 415 等契约里没有的状态码。
     */
    @PostMapping
    public void create(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireJsonContentType(request.getContentType());
        JsonNode body = ApiJson.parse(request.getInputStream().readAllBytes());
        TodoResponse todo = todoService.create(body.get("title"), body.get("body"));
        ApiJson.respond(response, HttpStatus.CREATED, ApiJson.write(todo));
    }

    /**
     * 契约第 4 节：删除成功返回 204 无响应体。
     * id 是 URL 路径段，必须能解析为正整数；空路径段（DELETE /api/todos/）同样
     * 属于"id 不是正整数"，按契约答 404 TODO_NOT_FOUND。
     */
    @DeleteMapping({ "/{id}", "/" })
    public void delete(@PathVariable(value = "id", required = false) String id,
            HttpServletResponse response) {
        todoService.delete(id == null ? "" : id);
        response.setStatus(HttpStatus.NO_CONTENT.value());
    }

    private static void requireJsonContentType(String contentType) {
        if (contentType == null) {
            throw ApiException.invalidJson("Content-Type 必须是 application/json");
        }
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(contentType);
        } catch (IllegalArgumentException ex) {
            throw ApiException.invalidJson("Content-Type 不是合法的媒体类型");
        }
        if (!"application".equalsIgnoreCase(mediaType.getType()) || !"json".equalsIgnoreCase(mediaType.getSubtype())) {
            throw ApiException.invalidJson("Content-Type 必须是 application/json");
        }
    }
}
