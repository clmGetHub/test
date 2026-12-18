package com.example.todo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.todo.entity.Todo;
import org.apache.ibatis.annotations.Mapper;

/**
 * 待办的数据存取接口（MyBatis-Plus）。
 * <p>
 * 继承 BaseMapper 获得 insert/selectById/deleteById 等标准操作；
 * id 由数据库自增生成（IdType.AUTO），插入后 MyBatis-Plus 会把生成的主键回填到实体。
 */
@Mapper
public interface TodoMapper extends BaseMapper<Todo> {
}
