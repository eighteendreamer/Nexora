package com.nexora.system.domain.model;

/**
 * 带来源标记的配置取值。
 *
 * <p>{@code sourceTenantId} 让来源可追溯：{@link ConfigOrigin#PLATFORM_DEFAULT}
 * 时固定为平台保留租户标识（{@code 0}），{@link ConfigOrigin#TENANT} 时为实际租户。
 *
 * @param value          取值
 * @param origin         来源
 * @param sourceTenantId 提供该值的租户标识
 * @param <T>            值类型
 */
public record ResolvedConfig<T>(T value, ConfigOrigin origin, long sourceTenantId) {

    /**
     * 构造租户级取值。
     *
     * @param value    取值
     * @param tenantId 租户标识
     * @param <T>      值类型
     * @return 带来源的取值
     */
    public static <T> ResolvedConfig<T> ofTenant(T value, long tenantId) {
        return new ResolvedConfig<>(value, ConfigOrigin.TENANT, tenantId);
    }

    /**
     * 构造平台默认取值。
     *
     * @param value 取值
     * @param <T>   值类型
     * @return 带来源的取值
     */
    public static <T> ResolvedConfig<T> ofPlatformDefault(T value) {
        return new ResolvedConfig<>(value, ConfigOrigin.PLATFORM_DEFAULT, 0L);
    }

    /** 是否为租户覆盖值（而非继承的平台默认）。 */
    public boolean isTenantOverride() {
        return origin == ConfigOrigin.TENANT;
    }
}
