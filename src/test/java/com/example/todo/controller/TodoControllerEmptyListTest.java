package com.example.todo.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.todo.common.ApiJson;
import com.example.todo.mapper.TodoMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * 契约第 2 节：无数据时返回空数组，不返回 null 或省略响应体。
 * <p>
 * 每个测试类前重建应用上下文，保证存储一定是空的。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
class TodoControllerEmptyListTest {

    @LocalServerPort
    private int port;

    /** 不连数据库：存储层用 Mockito 替身，findAllByIdDesc 默认返回空列表。 */
    @MockitoBean
    private TodoMapper todoMapper;

    @Test
    void listReturnsEmptyArrayWhenThereIsNoTodo() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/todos")).GET().build();

        HttpResponse<String> response =
                HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).isEqualTo(ApiJson.CONTENT_TYPE);
        assertThat(response.body()).isEqualTo("[]");
    }
}
