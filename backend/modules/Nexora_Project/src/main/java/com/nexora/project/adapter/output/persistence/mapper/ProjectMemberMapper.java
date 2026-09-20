package com.nexora.project.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectMemberEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目成员 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 成员上限与「至少一个 {@code ACTIVE OWNER}」的判定不在本层，
 * 后者需要仓储实现用 {@code FOR UPDATE} 加锁后再统计。
 */
@Mapper
public interface ProjectMemberMapper extends BaseMapper<ProjectMemberEntity> {
}
