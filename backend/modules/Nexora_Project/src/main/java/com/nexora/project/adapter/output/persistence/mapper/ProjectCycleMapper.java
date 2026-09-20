package com.nexora.project.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectCycleEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目迭代 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 「同一项目同时只有一个 {@code ACTIVE} 迭代」由库层部分唯一索引
 * {@code uk_project_cycle_active} 强制，本层不做「先查后写」。
 */
@Mapper
public interface ProjectCycleMapper extends BaseMapper<ProjectCycleEntity> {
}
