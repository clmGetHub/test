package com.example.todo.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.todo.common.ApiJson;
import com.example.todo.exception.ApiException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void unexpectedExceptionBecomes500InternalError() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handleUnexpected(new IllegalStateException("boom"), response);

        assertError(response, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR");
    }

    @Test
    void unknownPathBecomes404NotFound() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handleNotFound(new NoResourceFoundException(HttpMethod.GET, "/api/todos/1", "No static resource"),
                response);

        assertError(response, HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    @Test
    void businessExceptionKeepsItsStatusAndCode() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handleApiException(ApiException.invalidTitle("title 不能为空"), response);

        assertError(response, HttpStatus.BAD_REQUEST, "INVALID_TITLE");
        assertThat(readError(response).get("message").asString()).isEqualTo("title 不能为空");
    }

    private void assertError(MockHttpServletResponse response, HttpStatus status, String code) {
        assertThat(response.getStatus()).isEqualTo(status.value());
        assertThat(response.getHeader(HttpHeaders.CONTENT_TYPE)).isEqualTo(ApiJson.CONTENT_TYPE);
        JsonNode error = readError(response);
        assertThat(error.size()).isEqualTo(2);
        assertThat(error.get("code").asString()).isEqualTo(code);
        assertThat(error.get("message").asString()).isNotBlank();
    }

    private JsonNode readError(MockHttpServletResponse response) {
        JsonNode json = mapper.readTree(new String(response.getContentAsByteArray(), StandardCharsets.UTF_8));
        assertThat(json.size()).isEqualTo(1);
        JsonNode error = json.get("error");
        assertThat(error).isNotNull();
        return error;
    }
}
