package com.nexora.tenant.domain.repository;

import com.nexora.tenant.domain.model.FeatureKey;
import com.nexora.tenant.domain.model.TenantFeature;
import java.util.List;
import java.util.Optional;

/**
 * 租户功能开关仓储。
 */
public interface TenantFeatureRepository {

    /**
     * 保存开关。
     *
     * @param feature 开关聚合
     * @return 保存后的开关，已回填主键
     */
    TenantFeature save(TenantFeature feature);

    /**
     * 按租户与开关标识查询。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @return 开关，不存在时为空
     */
    Optional<TenantFeature> findByTenantAndKey(long tenantId, FeatureKey featureKey);

    /**
     * 查询租户全部开关。
     *
     * @param tenantId 租户标识
     * @return 开关列表
     */
    List<TenantFeature> findByTenant(long tenantId);

    /**
     * 统计租户已启用的开关数量。
     *
     * @param tenantId 租户标识
     * @return 数量
     */
    long countEnabledByTenant(long tenantId);
}
