package com.nexora.system.domain.repository;

import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import java.util.List;
import java.util.Optional;

/**
 * 功能开关仓储。与 {@link SystemConfigRepository} 同理，方法一律带 {@code tenantId}。
 */
public interface FeatureFlagRepository {

    /**
     * 保存（存在则更新）。
     *
     * @param flag 开关
     * @return 保存后的开关
     */
    FeatureFlag save(FeatureFlag flag);

    /**
     * 按租户与编码查询。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param code     开关编码
     * @return 开关，不存在时为空
     */
    Optional<FeatureFlag> find(long tenantId, FlagCode code);

    /**
     * 查某租户的全部开关。
     *
     * @param tenantId 租户标识
     * @return 开关列表
     */
    List<FeatureFlag> findAll(long tenantId);
}
