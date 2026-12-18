package com.example.todo.mapper;

import com.example.todo.entity.Todo;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 待办的内存存储：数据只在进程内保存，重启即清空，不写文件、数据库或外部缓存。
 * <p>
 * id 的分配和列表的写入在同一把锁内完成，所以并发新增时 id 唯一、不复用，
 * 列表里的顺序始终和 id 的顺序一致。
 */
@Repository
public class TodoMapper {

    private final Object lock = new Object();

    /** 按 id 升序追加；只有在持有锁时才会被修改。 */
    private final List<Todo> todos = new ArrayList<>();

    private long lastId = 0;

    public Todo insert(String title, Instant createdAt) {
        synchronized (lock) {
            long id = ++lastId;
            Todo todo = new Todo(id, title, createdAt);
            todos.add(todo);
            return todo;
        }
    }

    /**
     * 返回按 id 降序排列的快照（最新创建的在前），调用方可以随意读取。
     */
    public List<Todo> findAllByIdDesc() {
        synchronized (lock) {
            List<Todo> snapshot = new ArrayList<>(todos);
            Collections.reverse(snapshot);
            return List.copyOf(snapshot);
        }
    }
}
