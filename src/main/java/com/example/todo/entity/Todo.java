package com.example.todo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * 一条待办，对应表 public.todo。
 * <p>
 * id 是 GENERATED ALWAYS AS IDENTITY 主键（IdType.AUTO），插入时由数据库生成，
 * MyBatis-Plus 在 insert 后把生成的主键回填到实体，所以实体必须是可变 POJO 而不是 record；
 * created_at 默认 CURRENT_TIMESTAMP，同样由数据库生成。
 */
@TableName("todo")
public class Todo {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private String title;

    private String body;

    @TableField("completed")
    private Boolean completed;

    @TableField("created_at")
    private OffsetDateTime createdAt;

    public Todo() {
    }

    public Todo(Long id, String title, String body, Boolean completed, OffsetDateTime createdAt) {
        this.id = id;
        this.title = title;
        this.body = body;
        this.completed = completed;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public Boolean getCompleted() {
        return completed;
    }

    public void setCompleted(Boolean completed) {
        this.completed = completed;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    /** 数据库里的 timestamptz 转成契约用的 UTC Instant。 */
    public Instant createdAtInstant() {
        return createdAt == null ? null : createdAt.toInstant();
    }

    /** 测试与替身用：按 UTC Instant 构造。 */
    public static Todo of(long id, String title, String body, boolean completed, Instant createdAt) {
        return new Todo(id, title, body, completed,
                createdAt == null ? null : OffsetDateTime.ofInstant(createdAt, ZoneOffset.UTC));
    }
}
