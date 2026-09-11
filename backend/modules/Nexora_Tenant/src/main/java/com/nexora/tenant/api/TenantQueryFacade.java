package com.nexora.tenant.api;

import java.util.Optional;

/**
 * 租户查询门面，供其它模块依赖。
 *
 * <p>这是 Nexora_Tenant 对外暴露的查询能力边界。其它模块<strong>只能</strong>
 * 依赖本包（{@code com.nexora.tenant.api}），不得引用 domain / application /
 * adapter 下的任何类型——该约束由架构测试强制。
 *
 * <p>本门面只提供读取能力。租户的写操作不对外开放，必须经 HTTP 接口并受权限管控。
 */
public interface TenantQueryFacade {

    /**
     * 按标识查询租户快照。
     *
     * @param tenantId 租户标识
     * @return 租户快照，不存在时为空
     */
    Optional<TenantSnapshot> findById(long tenantId);

    /**
     * 判断租户当前是否可访问（状态为 ACTIVE 且未过期）。
     *
     * <p>供其它模块在放行请求前做快速校验。
     *
     * @param tenantId 租户标识
     * @return 可访问返回 true
     */
    boolean isAccessible(long tenantId);

    /**
     * 解析租户配置的生效值，含来源。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 生效值，租户与默认值中均不存在时为空
     */
    Optional<String> findSetting(long tenantId, String key);

    /**
     * 解析功能开关的生效状态。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @return 生效状态，未配置时回退到代码默认值
     */
    boolean isFeatureEnabled(long tenantId, String featureKey);
}
