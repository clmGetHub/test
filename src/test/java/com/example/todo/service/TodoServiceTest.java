package com.example.todo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.todo.dto.TodoResponse;
import com.example.todo.entity.Todo;
import com.example.todo.exception.ApiException;
import com.example.todo.mapper.TodoMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TodoServiceTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final TodoMapper todoMapper = new TodoMapper();
    private final TodoService service = new TodoService(todoMapper);

    @Test
    void listIsEmptyBeforeAnythingIsCreated() {
        assertThat(service.list()).isEmpty();
    }

    @Test
    void createValidatesTrimsAndStoresTheTitle() {
        TodoResponse created = service.create(title("  买牛奶 "));

        assertThat(created.id()).isEqualTo(1);
        assertThat(created.title()).isEqualTo("买牛奶");
        assertThat(created.createdAt()).matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z$");
        assertThat(service.list()).containsExactly(created);
    }

    @Test
    void listIsInDescendingIdOrder() {
        service.create(title("一"));
        service.create(title("二"));
        service.create(title("三"));

        List<Long> ids = service.list().stream().map(TodoResponse::id).toList();

        assertThat(ids).containsExactly(3L, 2L, 1L);
    }

    @Test
    void createRejectsInvalidTitleWithoutAdding() {
        assertThatThrownBy(() -> service.create(title("   "))).isInstanceOf(ApiException.class);

        assertThat(service.list()).isEmpty();
    }

    @Test
    void createdAtAlwaysHasThreeFractionDigits() {
        // Instant.toString() 对这个值会输出 2026-12-17T07:30:00Z，缺少小数部分。
        assertThat(format("2026-12-17T07:30:00Z")).isEqualTo("2026-12-17T07:30:00.000Z");
    }

    @Test
    void createdAtKeepsMilliseconds() {
        assertThat(format("2026-12-17T08:01:12.480Z")).isEqualTo("2026-12-17T08:01:12.480Z");
    }

    @Test
    void createdAtTruncatesToMilliseconds() {
        assertThat(format("2026-12-17T08:01:12.480123Z")).isEqualTo("2026-12-17T08:01:12.480Z");
    }

    @Test
    void createdAtIsConvertedToUtc() {
        assertThat(format("2026-12-17T15:30:00+08:00")).isEqualTo("2026-12-17T07:30:00.000Z");
    }

    private JsonNode title(String title) {
        return mapper.readTree(mapper.writeValueAsString(Map.of("title", title))).get("title");
    }

    private String format(String createdAt) {
        TodoMapper mapper = new TodoMapper();
        mapper.insert("买牛奶", Instant.parse(createdAt));
        return new TodoService(mapper).list().get(0).createdAt();
    }
}
