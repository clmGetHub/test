package com.example.todo.mapper;

import com.example.todo.entity.Todo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 基于 PostgreSQL 的待办存取实现。
 * <p>
 * 表 public.todo：id integer（GENERATED ALWAYS AS IDENTITY 主键）、
 * title varchar(200) 非空、created_at timestamptz 默认 CURRENT_TIMESTAMP。
 * id 和 created_at 都由数据库生成，INSERT 用 RETURNING 取回。
 */
@Repository
public class JdbcTodoMapper implements TodoMapper {

    private static final String INSERT_SQL =
            "INSERT INTO todo (title) VALUES (?) RETURNING id, title, created_at";
    private static final String SELECT_ALL_DESC_SQL =
            "SELECT id, title, created_at FROM todo ORDER BY id DESC";

    private final JdbcTemplate jdbcTemplate;

    public JdbcTodoMapper(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Todo insert(String title) {
        return jdbcTemplate.query(INSERT_SQL, rs -> {
            rs.next();
            return mapRow(rs);
        }, title);
    }

    @Override
    public List<Todo> findAllByIdDesc() {
        return jdbcTemplate.query(SELECT_ALL_DESC_SQL, (rs, rowNum) -> mapRow(rs));
    }

    private static Todo mapRow(ResultSet rs) throws SQLException {
        return new Todo(
                rs.getLong("id"),
                rs.getString("title"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
