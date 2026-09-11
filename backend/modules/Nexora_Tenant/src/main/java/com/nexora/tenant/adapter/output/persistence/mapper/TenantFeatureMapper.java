package com.nexora.tenant.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.tenant.adapter.output.persistence.entity.TenantFeatureEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 租户功能开关 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 * 复杂查询通过 {@code QueryWrapper} 在仓储实现中组合。
 */
@Mapper
public interface TenantFeatureMapper extends BaseMapper<TenantFeatureEntity> {
}
