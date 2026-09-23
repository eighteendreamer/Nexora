package com.nexora.task.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.task.adapter.output.persistence.entity.TaskCommentEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 任务评论 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface TaskCommentMapper extends BaseMapper<TaskCommentEntity> {
}
