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
import static org.mockito.ArgumentMatchers.isNull;
import java.util.Map;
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
                Todo.of(3, "三", null, false, NOW),
                Todo.of(2, "二", "详情", true, NOW),
                Todo.of(1, "一", null, false, NOW)));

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
        when(todoMapper.selectById(1L)).thenReturn(Todo.of(1, "买牛奶", "去楼下超市", false, NOW));

        TodoResponse created = newService().create(title("  买牛奶 "), body("去楼下超市"));

        assertThat(created.id()).isEqualTo(1);
        assertThat(created.title()).isEqualTo("买牛奶");
        assertThat(created.body()).isEqualTo("去楼下超市");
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
        assertThatThrownBy(() -> newService().create(title("   "), null)).isInstanceOf(ApiException.class);

        verify(todoMapper, org.mockito.Mockito.never()).insert(any(Todo.class));
    }

    // ---------- body ----------

    @Test
    void createWithoutBodyGetsNullBody() {
        Todo stored = Todo.of(1, "寄快递", null, false, NOW);
        when(todoMapper.insert(any(Todo.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Todo.class).setId(1L);
            return 1;
        });
        when(todoMapper.selectById(1L)).thenReturn(stored);

        TodoResponse created = newService().create(title("寄快递"), null);

        assertThat(created.body()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = { "{\"body\":123}", "{\"body\":true}", "{\"body\":[]}", "{\"body\":{}}" })
    void createWithNonStringBodyThrowsInvalidBody(String body) {
        JsonNode bodyNode = mapper.readTree(body).get("body");

        assertThatThrownBy(() -> newService().create(title("买牛奶"), bodyNode))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_BODY");
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "   ", "\t\n", " " })
    void createWithBlankBodyThrowsInvalidBody(String body) {
        assertThatThrownBy(() -> newService().create(title("买牛奶"), body(body)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_BODY");
    }

    @Test
    void createWithTooLongBodyThrowsInvalidBody() {
        assertThatThrownBy(() -> newService().create(title("买牛奶"), body("a".repeat(2001))))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_BODY");
    }

    @Test
    void createAcceptsBodyOf2000CodePoints() {
        when(todoMapper.insert(any(Todo.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Todo.class).setId(1L);
            return 1;
        });
        when(todoMapper.selectById(1L)).thenReturn(Todo.of(1, "买牛奶", "a", false, NOW));

        assertThat(newService().create(title("买牛奶"), body("a".repeat(2000))).id()).isEqualTo(1);
    }

    @Test
    void patchUpdatesBodyAndKeepsOtherFields() {
        Todo stored = Todo.of(1, "买牛奶", null, false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody(null, "\"  去楼下超市  \"", null));

        assertThat(updated.body()).isEqualTo("去楼下超市");
        assertThat(updated.title()).isEqualTo("买牛奶");
        assertThat(updated.completed()).isFalse();
    }

    @Test
    void patchWithNullBodySetsBodyColumnToNullInUpdateWrapper() {
        Todo stored = Todo.of(1, "买牛奶", "旧详情", false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody(null, "null", null));

        assertThat(updated.body()).isNull();
        // 防回归：NULL 必须出现在 update wrapper 的 SET 子句里；旧实现用 updateById 会忽略 null。
        org.mockito.ArgumentCaptor<com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Todo>> captor =
                org.mockito.ArgumentCaptor.forClass(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class);
        verify(todoMapper).update(isNull(), captor.capture());
        String sqlSet = captor.getValue().getSqlSet();
        assertThat(sqlSet).contains("body");
        assertThat(captor.getValue().getParamNameValuePairs().values()).containsNull();
    }

    @Test
    void patchUpdatesMultipleFieldsAtOnce() {
        Todo stored = Todo.of(1, "买牛奶", null, false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1",
                patchBody("  买两瓶牛奶 ", "\"楼下超市促销\"", "true"));

        assertThat(updated.title()).isEqualTo("买两瓶牛奶");
        assertThat(updated.body()).isEqualTo("楼下超市促销");
        assertThat(updated.completed()).isTrue();
    }

    @Test
    void patchWithInvalidBodyThrowsInvalidBodyWithoutUpdating() {
        assertThatThrownBy(() -> newService().patch("1", patchBody(null, "123", null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_BODY");

        verify(todoMapper, org.mockito.Mockito.never()).update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class));
    }

    @Test
    void patchBodyOnlyIsNotEmptyPatch() {
        Todo stored = Todo.of(1, "买牛奶", null, false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody(null, "null", null));

        assertThat(updated.body()).isNull();
    }

    @Test
    void patchUpdatesTitleOnlyAndKeepsIdAndCreatedAt() {
        Todo stored = Todo.of(1, "买牛奶", null, false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody("  买两瓶牛奶 ", null, null));

        assertThat(updated.id()).isEqualTo(1);
        assertThat(updated.title()).isEqualTo("买两瓶牛奶");
        assertThat(updated.completed()).isFalse();
        assertThat(updated.createdAt()).isEqualTo("2026-12-17T07:30:00.480Z");
        verify(todoMapper).update(isNull(), org.mockito.ArgumentMatchers.<com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Todo>>argThat(wrapper ->
                wrapper.getSqlSet().contains("title") && !wrapper.getSqlSet().contains("completed")));
    }

    @Test
    void patchUpdatesCompletedOnlyAndKeepsTitle() {
        Todo stored = Todo.of(1, "买牛奶", null, false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody(null, null, "true"));

        assertThat(updated.id()).isEqualTo(1);
        assertThat(updated.title()).isEqualTo("买牛奶");
        assertThat(updated.completed()).isTrue();
        assertThat(updated.createdAt()).isEqualTo("2026-12-17T07:30:00.480Z");
    }

    @Test
    void patchUpdatesBothFieldsAtOnce() {
        Todo stored = Todo.of(1, "买牛奶", null, true, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

        TodoResponse updated = newService().patch("1", patchBody("寄快递", null, "false"));

        assertThat(updated.title()).isEqualTo("寄快递");
        assertThat(updated.completed()).isFalse();
    }

    @Test
    void patchIgnoresUnknownFields() {
        Todo stored = Todo.of(1, "买牛奶", null, false, NOW);
        when(todoMapper.selectById(1L)).thenReturn(stored);
        when(todoMapper.update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class))).thenReturn(1);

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

        verify(todoMapper, org.mockito.Mockito.never()).update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class));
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
        assertThatThrownBy(() -> newService().patch("1", patchBody(" ", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("INVALID_TITLE");

        verify(todoMapper, org.mockito.Mockito.never()).update(isNull(), org.mockito.ArgumentMatchers.any(com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper.class));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "abc", "99999999999999999999" })
    void patchWithInvalidIdThrowsTodoNotFound(String id) {
        assertThatThrownBy(() -> newService().patch(id, patchBody("x", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("TODO_NOT_FOUND");

        verify(todoMapper, org.mockito.Mockito.never()).selectById(anyLong());
    }

    @Test
    void patchOfUnknownIdThrowsTodoNotFound() {
        when(todoMapper.selectById(42L)).thenReturn(null);

        assertThatThrownBy(() -> newService().patch("42", patchBody("x", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode().name()).isEqualTo("TODO_NOT_FOUND");
    }

    /** 构造 PATCH 请求体；三个参数都为 null 时返回空对象。 */
    private JsonNode patchBody(String title, String bodyLiteral, String completedLiteral) {
        StringBuilder json = new StringBuilder("{");
        boolean first = true;
        if (title != null) {
            json.append("\"title\":").append(mapper.writeValueAsString(title));
            first = false;
        }
        if (bodyLiteral != null) {
            if (!first) {
                json.append(',');
            }
            json.append("\"body\":").append(bodyLiteral);
            first = false;
        }
        if (completedLiteral != null) {
            if (!first) {
                json.append(',');
            }
            json.append("\"completed\":").append(completedLiteral);
        }
        return mapper.readTree(json.append('}').toString());
    }

    private JsonNode body(String body) {
        return mapper.readTree(mapper.writeValueAsString(java.util.Map.of("body", body))).get("body");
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
