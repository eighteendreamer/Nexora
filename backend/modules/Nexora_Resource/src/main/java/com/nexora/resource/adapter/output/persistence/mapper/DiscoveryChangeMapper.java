package com.nexora.resource.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.resource.adapter.output.persistence.entity.DiscoveryChangeEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 差异 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface DiscoveryChangeMapper extends BaseMapper<DiscoveryChangeEntity> {
}
