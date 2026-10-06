package com.nexora.resource.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.resource.adapter.output.persistence.entity.ResourceApplicationEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 应用 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface ResourceApplicationMapper extends BaseMapper<ResourceApplicationEntity> {
}
