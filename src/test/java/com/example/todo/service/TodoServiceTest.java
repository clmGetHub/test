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
import static org.mockito.ArgumentMatchers.argThat;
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
                Todo.of(3, "三", false, NOW),
                Todo.of(2, "二", true, NOW),
                Todo.of(1, "一", false, NOW)));

        List<TodoResponse> list = newService().list();

        assertThat(list).extracting(TodoResponse::id).containsExactly(3L, 2L, 1L);
        assertThat(list).extracting(TodoResponse::title).containsExactly("三", "二", "一");
        assertThat(list).extracting(TodoResponse::completed).containsExactly(false, true, false);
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
        when(todoMapper.selectById(1L)).thenReturn(Todo.of(1, "买牛奶", false, NOW));

        TodoResponse created = newService().create(title("  买牛奶 "));

        assertThat(created.id()).isEqualTo(1);
        assertThat(created.title()).isEqualTo("买牛奶");
        assertThat(created.completed()).isFalse();
        assertThat(created.createdAt()).isEqualTo("2026-12-17T07:30:00.480Z");
        verify(todoMapper).insert(org.mockito.ArgumentMatchers.<Todo>argThat(
                entity -> Boolean.FALSE.equals(entity.getCompleted())));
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
    void patchUpdatesTitleOnlyAndKeepsIdAndCreatedAt() {
        Todo stored = Todo.of(1, "买牛奶", false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.updateById(any(Todo.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody("  买两瓶牛奶 ", null));

        assertThat(updated.id()).isEqualTo(1);
        assertThat(updated.title()).isEqualTo("买两瓶牛奶");
        assertThat(updated.completed()).isFalse();
        assertThat(updated.createdAt()).isEqualTo("2026-12-17T07:30:00.480Z");
        verify(todoMapper).updateById(org.mockito.ArgumentMatchers.<Todo>argThat(entity ->
                "买两瓶牛奶".equals(entity.getTitle()) && Boolean.FALSE.equals(entity.getCompleted())));
    }

    @Test
    void patchUpdatesCompletedOnlyAndKeepsTitle() {
        Todo stored = Todo.of(1, "买牛奶", false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.updateById(any(Todo.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody(null, "true"));

        assertThat(updated.id()).isEqualTo(1);
        assertThat(updated.title()).isEqualTo("买牛奶");
        assertThat(updated.completed()).isTrue();
        assertThat(updated.createdAt()).isEqualTo("2026-12-17T07:30:00.480Z");
    }

    @Test
    void patchUpdatesBothFieldsAtOnce() {
        Todo stored = Todo.of(1, "买牛奶", true, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.updateById(any(Todo.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody("寄快递", "false"));

        assertThat(updated.title()).isEqualTo("寄快递");
        assertThat(updated.completed()).isFalse();
    }

    @Test
    void patchIgnoresUnknownFields() {
        Todo stored = Todo.of(1, "买牛奶", false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.updateById(any(Todo.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1",
                mapper.readTree("{\"title\":\"寄快递\",\"id\":999,\"extra\":true}"));

        assertThat(updated.title()).isEqualTo("寄快递");
        assertThat(updated.id()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = { "{}", "{\"id\":1}", "{\"createdAt\":\"2026-12-18T00:00:00.000Z\"}" })
    void patchWithoutTitleOrCompletedThrowsEmptyPatch(String body) {
        assertThatThrownBy(() -> newService().patch("1", mapper.readTree(body)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("EMPTY_PATCH");

        verify(todoMapper, org.mockito.Mockito.never()).updateById(any(Todo.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"completed\":\"yes\"}", "{\"completed\":1}", "{\"completed\":null }" })
    void patchWithNonBooleanCompletedThrowsInvalidJson(String body) {
        assertThatThrownBy(() -> newService().patch("1", mapper.readTree(body)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_JSON");
    }

    @Test
    void patchWithInvalidTitleThrowsInvalidTitleWithoutUpdating() {
        assertThatThrownBy(() -> newService().patch("1", patchBody(" ", null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_TITLE");

        verify(todoMapper, org.mockito.Mockito.never()).updateById(any(Todo.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "abc", "99999999999999999999" })
    void patchWithInvalidIdThrowsTodoNotFound(String id) {
        assertThatThrownBy(() -> newService().patch(id, patchBody("x", null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("TODO_NOT_FOUND");

        verify(todoMapper, org.mockito.Mockito.never()).selectById(anyLong());
    }

    @Test
    void patchOfUnknownIdThrowsTodoNotFound() {
        when(todoMapper.selectById(42L)).thenReturn(null);

        assertThatThrownBy(() -> newService().patch("42", patchBody("x", null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("TODO_NOT_FOUND");
    }

    /** 构造 PATCH 请求体；两个参数都为 null 时返回空对象。 */
    private JsonNode patchBody(String title, String completedLiteral) {
        StringBuilder json = new StringBuilder("{");
        if (title != null) {
            json.append("\"title\":").append(mapper.writeValueAsString(title));
        }
        if (completedLiteral != null) {
            if (title != null) {
                json.append(',');
            }
            json.append("\"completed\":").append(completedLiteral);
        }
        return mapper.readTree(json.append('}').toString());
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
