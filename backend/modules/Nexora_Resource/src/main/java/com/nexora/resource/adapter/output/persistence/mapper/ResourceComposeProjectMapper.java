package com.nexora.resource.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.resource.adapter.output.persistence.entity.ResourceComposeProjectEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * Compose 项目 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface ResourceComposeProjectMapper extends BaseMapper<ResourceComposeProjectEntity> {
}
