package com.example.todo.common;

import com.example.todo.dto.ApiErrorResponse;
import com.example.todo.exception.ApiErrorCode;
import com.example.todo.exception.ApiException;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 统一的 JSON 读写与响应输出。
 * <p>
 * 响应不交给 Spring 的消息转换器自动序列化，而是显式写出 JSON 文本和 Content-Type，
 * 这样响应体字段和状态码都由这里决定，不随框架默认配置变化。
 */
public final class ApiJson {

    /** 契约通用约定里的响应体类型。 */
    public static final String CONTENT_TYPE = "application/json;charset=utf-8";

    /** 请求体必须是单个合法的 JSON 文档，末尾多出内容也算非法。 */
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private ApiJson() {
    }

    /**
     * 解析请求体。不是合法 JSON 时抛出 {@link ApiException}（400 INVALID_JSON）。
     */
    public static JsonNode parse(byte[] body) {
        JsonNode json;
        try {
            json = MAPPER.readTree(body);
        } catch (JacksonException ex) {
            throw ApiException.invalidJson("请求体不是合法的 JSON");
        }
        // 空请求体不是合法的 JSON 文档，Jackson 对此返回缺失节点而不是抛异常。
        if (json == null || json.isMissingNode()) {
            throw ApiException.invalidJson("请求体不是合法的 JSON");
        }
        return json;
    }

    public static String write(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    public static void respond(HttpServletResponse response, HttpStatusCode status, String body) {
        response.setStatus(status.value());
        response.setHeader(HttpHeaders.CONTENT_TYPE, CONTENT_TYPE);
        try {
            response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw new UncheckedIOException("写入响应失败", ex);
        }
    }

    public static void respondError(HttpServletResponse response, HttpStatusCode status, ApiErrorCode code,
            String message) {
        respond(response, status, write(ApiErrorResponse.of(code, message)));
    }
}
