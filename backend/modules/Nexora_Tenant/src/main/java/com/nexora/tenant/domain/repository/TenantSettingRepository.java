package com.nexora.tenant.domain.repository;

import com.nexora.tenant.domain.model.SettingKey;
import com.nexora.tenant.domain.model.TenantSetting;
import java.util.List;
import java.util.Optional;

/**
 * 租户配置仓储。
 */
public interface TenantSettingRepository {

    /**
     * 保存配置项。
     *
     * @param setting 配置聚合
     * @return 保存后的配置，已回填主键
     */
    TenantSetting save(TenantSetting setting);

    /**
     * 按租户与配置键查询。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 配置项，不存在时为空
     */
    Optional<TenantSetting> findByTenantAndKey(long tenantId, SettingKey key);

    /**
     * 查询租户全部配置项。
     *
     * @param tenantId 租户标识
     * @return 配置项列表
     */
    List<TenantSetting> findByTenant(long tenantId);

    /**
     * 删除配置项。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 是否确实删除了记录
     */
    boolean deleteByTenantAndKey(long tenantId, SettingKey key);

    /**
     * 统计租户配置项数量。
     *
     * @param tenantId 租户标识
     * @return 数量
     */
    long countByTenant(long tenantId);
}
