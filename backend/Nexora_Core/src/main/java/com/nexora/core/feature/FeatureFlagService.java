package com.nexora.core.feature;

/**
 * Feature Flag 基础能力。
 *
 * <p>对应实施文档 §10「Feature Flag」与 §11「租户级 Feature Flag」。
 *
 * <p>AGENTS.md 规定：只要配置会影响租户业务行为，就必须支持按租户维度生效。
 * 因此接口从第一天起即提供租户维度的重载，默认实现按「租户覆盖 -> 全局 -> 默认值」解析。
 */
public interface FeatureFlagService {

    /**
     * 按全局维度判断开关是否启用。
     *
     * @param flagKey 开关标识
     * @return 是否启用
     */
    boolean isEnabled(String flagKey);

    /**
     * 按租户维度判断开关是否启用。
     *
     * @param flagKey  开关标识
     * @param tenantId 租户标识，为 {@code null} 时退化为全局判断
     * @return 是否启用
     */
    boolean isEnabled(String flagKey, String tenantId);

    /**
     * 断言开关已启用，否则抛出 {@code FEATURE_DISABLED}。
     *
     * @param flagKey 开关标识
     */
    void require(String flagKey);
}
