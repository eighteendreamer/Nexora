package com.nexora.project.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.project.adapter.output.persistence.entity.ProjectViewEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 项目视图 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * {@code filter_json} 是 {@code jsonb}，写入路径必须经过实体上的
 * {@link com.nexora.project.adapter.output.persistence.JsonbStringTypeHandler}。
 */
@Mapper
public interface ProjectViewMapper extends BaseMapper<ProjectViewEntity> {
}
