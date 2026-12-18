package com.example.todo.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.todo.entity.Todo;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;

/**
 * JDBC 存取实现的单元测试：JdbcTemplate 用 Mockito 打桩，不连真实数据库。
 * <p>
 * SQL 是否真的能在 PostgreSQL 上执行，需要等用户配好密码后做集成验证，
 * 这不在单元测试的范围内。
 */
class JdbcTodoMapperTest {

    @Test
    void insertUsesReturningAndMapsGeneratedIdAndCreatedAt() throws Exception {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        JdbcTodoMapper mapper = new JdbcTodoMapper(jdbcTemplate);

        // 模拟 JdbcTemplate.query(String, ResultSetExtractor, Object...) 执行 INSERT...RETURNING。
        @SuppressWarnings("unchecked")
        ArgumentCaptor<ResultSetExtractor<Todo>> extractorCaptor = ArgumentCaptor.forClass(ResultSetExtractor.class);
        ResultSet rs = mock(ResultSet.class);
        when(rs.getLong("id")).thenReturn(7L);
        when(rs.getString("title")).thenReturn("买牛奶");
        when(rs.getObject("created_at", OffsetDateTime.class))
                .thenReturn(OffsetDateTime.of(2026, 12, 17, 7, 30, 0, 480_000_000, ZoneOffset.UTC));
        when(jdbcTemplate.query(org.mockito.ArgumentMatchers.anyString(), extractorCaptor.capture(),
                org.mockito.ArgumentMatchers.eq("买牛奶")))
                .thenAnswer(invocation -> extractorCaptor.getValue().extractData(rs));

        Todo inserted = mapper.insert("买牛奶");

        // INSERT 语句必须带 RETURNING，且只插入 title（id 和 created_at 由数据库生成）。
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), anyResultSetExtractor(),
                org.mockito.ArgumentMatchers.eq("买牛奶"));
        assertThat(sqlCaptor.getValue()).isEqualTo("INSERT INTO todo (title) VALUES (?) RETURNING id, title, created_at");
        assertThat(inserted.id()).isEqualTo(7L);
        assertThat(inserted.title()).isEqualTo("买牛奶");
        assertThat(inserted.createdAt()).isEqualTo(Instant.parse("2026-12-17T07:30:00.480Z"));
    }

    @Test
    void selectAllOrdersByIdDescending() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        JdbcTodoMapper mapper = new JdbcTodoMapper(jdbcTemplate);

        when(jdbcTemplate.query(org.mockito.ArgumentMatchers.anyString(), anyRowMapper()))
                .thenReturn(List.of(new Todo(2, "二", Instant.EPOCH), new Todo(1, "一", Instant.EPOCH)));

        List<Todo> todos = mapper.findAllByIdDesc();

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).query(sqlCaptor.capture(), anyRowMapper());
        assertThat(sqlCaptor.getValue())
                .isEqualTo("SELECT id, title, created_at FROM todo ORDER BY id DESC");
        assertThat(todos).extracting(Todo::id).containsExactly(2L, 1L);
    }

    @SuppressWarnings("unchecked")
    private static ResultSetExtractor<Todo> anyResultSetExtractor() {
        return org.mockito.ArgumentMatchers.any(ResultSetExtractor.class);
    }

    @SuppressWarnings("unchecked")
    private static org.springframework.jdbc.core.RowMapper<Todo> anyRowMapper() {
        return org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.RowMapper.class);
    }
}
