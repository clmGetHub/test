package com.example.todo.mapper;

import com.example.todo.entity.Todo;
import java.util.List;

/**
 * 待办的数据存取接口。实现负责 id 生成（数据库自增）和排序（id 降序）。
 */
public interface TodoMapper {

    /** 插入一条待办，返回数据库生成的完整记录（含自增 id 和数据库生成的 created_at）。 */
    Todo insert(String title);

    /** 返回按 id 降序排列的全部待办（最新创建的在前）。 */
    List<Todo> findAllByIdDesc();
}
