package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.SystemConfig;
import java.util.List;
import java.util.Optional;

/**
 * 系统参数仓储。
 *
 * <p><strong>所有方法都必须显式带 {@code tenantId}</strong>，且不提供「不带租户查全部」
 * 的重载：否则调用方很容易写出「忘了带租户」的查询，表现为跨租户读到别人的配置——
 * 这类错误不会报错，只会让某个租户看到另一个租户的设置。
 *
 * <p>平台默认值用 {@code tenantId = 0} 表示，与租户级数据在同一张表。
 */
public interface SystemConfigRepository {

    /**
     * 保存（存在则更新）。
     *
     * @param config 配置
     * @return 保存后的配置
     */
    SystemConfig save(SystemConfig config);

    /**
     * 按租户与键查询。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param key      配置键
     * @return 配置，不存在时为空
     */
    Optional<SystemConfig> find(long tenantId, ConfigKey key);

    /**
     * 查某租户的全部配置。
     *
     * @param tenantId 租户标识
     * @return 配置列表
     */
    List<SystemConfig> findAll(long tenantId);

    /**
     * 删除某租户的配置（用于「恢复默认」）。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 是否确实删除了记录
     */
    boolean delete(long tenantId, ConfigKey key);
}
