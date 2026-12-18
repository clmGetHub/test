package com.example.todo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.todo.entity.Todo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class TodoMapperTest {

    private static final Instant NOW = Instant.parse("2026-12-17T07:30:00.000Z");

    @Test
    void idsStartAtOneAndIncreaseByOne() {
        TodoMapper mapper = new TodoMapper();

        assertThat(mapper.insert("一", NOW).id()).isEqualTo(1);
        assertThat(mapper.insert("二", NOW).id()).isEqualTo(2);
        assertThat(mapper.insert("三", NOW).id()).isEqualTo(3);
    }

    @Test
    void storesTitleAndCreatedAt() {
        TodoMapper mapper = new TodoMapper();

        Todo stored = mapper.insert("买牛奶", NOW);

        assertThat(stored.title()).isEqualTo("买牛奶");
        assertThat(stored.createdAt()).isEqualTo(NOW);
        assertThat(mapper.findAllByIdDesc()).containsExactly(stored);
    }

    @Test
    void listIsEmptyBeforeAnythingIsInserted() {
        assertThat(new TodoMapper().findAllByIdDesc()).isEmpty();
    }

    @Test
    void listIsInDescendingIdOrder() {
        TodoMapper mapper = new TodoMapper();
        mapper.insert("一", NOW);
        mapper.insert("二", NOW);
        mapper.insert("三", NOW);

        List<Long> ids = mapper.findAllByIdDesc().stream().map(Todo::id).toList();

        assertThat(ids).containsExactly(3L, 2L, 1L);
    }

    @Test
    void concurrentInsertsGetUniqueSequentialIdsAndNoneIsLost() throws Exception {
        TodoMapper mapper = new TodoMapper();
        int count = 500;

        List<Long> ids = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(16)) {
            List<Callable<Todo>> tasks = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                tasks.add(() -> mapper.insert("并发 " + index, NOW));
            }
            for (Future<Todo> future : executor.invokeAll(tasks)) {
                ids.add(future.get().id());
            }
        }

        Set<Long> unique = new HashSet<>(ids);
        assertThat(unique).hasSize(count);
        assertThat(unique).containsExactlyInAnyOrderElementsOf(range(1, count));
        assertThat(mapper.findAllByIdDesc().stream().map(Todo::id).toList())
                .containsExactlyElementsOf(range(count, 1));
    }

    private static List<Long> range(int fromInclusive, int toInclusive) {
        List<Long> values = new ArrayList<>();
        if (fromInclusive <= toInclusive) {
            for (long i = fromInclusive; i <= toInclusive; i++) {
                values.add(i);
            }
        } else {
            for (long i = fromInclusive; i >= toInclusive; i--) {
                values.add(i);
            }
        }
        return Collections.unmodifiableList(values);
    }
}
