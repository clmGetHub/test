package com.example.todo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.todo.dto.TodoResponse;
import com.example.todo.entity.Todo;
import com.example.todo.exception.ApiException;
import com.example.todo.mapper.TodoMapper;
import java.time.Instant;
import java.util.List;
import static org.mockito.ArgumentMatchers.anyLong;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 业务层的单元测试：存储层用 Mockito 打桩，不连真实数据库。
 */
@ExtendWith(MockitoExtension.class)
class TodoServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T07:30:00.480Z");

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Mock
    private TodoMapper todoMapper;

    private TodoService newService() {
        return new TodoService(todoMapper);
    }

    @Test
    void listIsEmptyWhenThereAreNoTodos() {
        when(todoMapper.selectList(any())).thenReturn(List.of());

        assertThat(newService().list()).isEmpty();
    }

    @Test
    void listMapsDatabaseRowsInGivenOrder() {
        // mapper 返回的顺序就是响应的顺序（id 降序），service 不再排序。
        when(todoMapper.selectList(any())).thenReturn(List.of(
                Todo.of(3, "三", NOW),
                Todo.of(2, "二", NOW),
                Todo.of(1, "一", NOW)));

        List<TodoResponse> list = newService().list();

        assertThat(list).extracting(TodoResponse::id).containsExactly(3L, 2L, 1L);
        assertThat(list).extracting(TodoResponse::title).containsExactly("三", "二", "一");
        assertThat(list).allMatch(response -> response.createdAt().equals("2026-12-17T07:30:00.480Z"));
    }

    @Test
    void createValidatesTrimsAndPassesTheTitleToTheMapper() {
        // MyBatis-Plus 的主键回填：insert 后实体的 id 字段被填充，service 再按 id 回查 created_at。
        // 模拟 MyBatis-Plus 的主键回填：insert 后实体上带上生成的 id。
        when(todoMapper.insert(any(Todo.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Todo.class).setId(1L);
            return 1;
        });
        when(todoMapper.selectById(1L)).thenReturn(Todo.of(1, "买牛奶", NOW));

        TodoResponse created = newService().create(title("  买牛奶 "));

        assertThat(created.id()).isEqualTo(1);
        assertThat(created.title()).isEqualTo("买牛奶");
        assertThat(created.createdAt()).isEqualTo("2026-12-17T07:30:00.480Z");
        verify(todoMapper).insert(any(Todo.class));
    }

    @Test
    void deleteRemovesTheRowAndReturnsNothing() {
        when(todoMapper.deleteById(7L)).thenReturn(1);

        newService().delete("7");

        verify(todoMapper).deleteById(7L);
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "abc", "1.5", " 1", "999999999999999999999", "" })
    void deleteWithInvalidIdThrowsTodoNotFoundWithoutTouchingStorage(String id) {
        assertThatThrownBy(() -> newService().delete(id)).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("TODO_NOT_FOUND");

        verify(todoMapper, org.mockito.Mockito.never()).deleteById(anyLong());
    }

    @Test
    void deleteOfUnknownIdThrowsTodoNotFound() {
        when(todoMapper.deleteById(42L)).thenReturn(0);

        assertThatThrownBy(() -> newService().delete("42")).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("TODO_NOT_FOUND");
    }

    @Test
    void createRejectsInvalidTitleWithoutTouchingTheStorage() {
        assertThatThrownBy(() -> newService().create(title("   "))).isInstanceOf(ApiException.class);

        verify(todoMapper, org.mockito.Mockito.never()).insert(any(Todo.class));
    }

    @Test
    void createdAtAlwaysHasThreeFractionDigits() {
        // Instant.toString() 对毫秒为 0 的值会省略小数部分，如 2026-12-17T07:30:00Z。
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
        return TodoService.formatCreatedAt(Instant.parse(createdAt));
    }
}
