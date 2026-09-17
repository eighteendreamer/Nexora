package com.nexora.core.config;

/**
 * 带来源标记的配置取值（跨模块共享契约）。
 *
 * <p><strong>一律返回本类型，不返回裸值</strong>：调用方需要知道自己拿到的是
 * 租户配置还是平台默认。少了来源标记，调用方就只能自己再查一次平台值来判断，
 * 等于把「两级配置」的语义复制到每个调用方——而这类复制迟早出现
 * 「有的地方会回落、有的不会」，且只在特定租户下复现，极难排查。
 *
 * <p>{@code sourceTenantId} 让来源可追溯：{@link ConfigOrigin#PLATFORM_DEFAULT}
 * 时固定为平台保留租户标识（{@code 0}），{@link ConfigOrigin#TENANT} 时为实际租户。
 *
 * <p><strong>为什么放在 Core</strong>：与 {@link ConfigOrigin} 同属平台级的两级配置契约。
 * 门面、领域解析器、缓存失效等角色都围绕同一个「取值 + 来源」结构协作，
 * 若各模块各自定义同名类型，跨模块传递时就必须层层转换，
 * 而每次转换都是一次可能漏字段、改语义的机会。
 *
 * <p>本类型曾被 Nexora_System（M04）重复定义两份
 * （{@code domain.model} 与 {@code api} 各一份，实现完全相同）；上提 Core 后已删除。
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
