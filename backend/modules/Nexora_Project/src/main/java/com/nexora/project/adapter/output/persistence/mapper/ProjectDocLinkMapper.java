package com.nexora.project.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectDocLinkEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目文档链接 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface ProjectDocLinkMapper extends BaseMapper<ProjectDocLinkEntity> {
}
