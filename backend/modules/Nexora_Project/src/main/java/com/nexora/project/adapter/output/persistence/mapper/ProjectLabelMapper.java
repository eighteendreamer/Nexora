package com.nexora.project.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectLabelEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目标签 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 「编码在项目内唯一」由库层 {@code uk_project_label} 保证。
 */
@Mapper
public interface ProjectLabelMapper extends BaseMapper<ProjectLabelEntity> {
}
