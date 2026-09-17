package com.nexora.system.domain.model;

import java.util.Objects;

/**
 * 功能开关。
 *
 * <p>两级配置：{@code tenantId = 0} 为平台默认，租户可覆盖。
 *
 * <p><strong>「平台硬关」是本聚合的核心语义</strong>（决策 D12）：平台级关闭时，
 * 租户无论怎么配都不生效。若简单按「租户优先」合并，平台就失去了紧急关停能力——
 * 而这个能力只在事故时用得上，平时不会发现它坏了，所以必须显式实现并测试。
 *
 * @param tenantId    租户标识，{@code 0} 表示平台默认
 * @param code        开关编码
 * @param enabled     是否开启
 * @param description 说明
 */
public record FeatureFlag(long tenantId, FlagCode code, boolean enabled, String description) {

    /** 平台保留租户标识，用于承载平台默认值。 */
    public static final long PLATFORM_TENANT_ID = 0L;

    public FeatureFlag {
        Objects.requireNonNull(code, "开关编码不能为空");
    }

    /**
     * 构造开关。
     *
     * @param tenantId    租户标识
     * @param code        编码
     * @param enabled     是否开启
     * @param description 说明
     * @return 开关
     */
    public static FeatureFlag of(
            long tenantId, FlagCode code, boolean enabled, String description) {
        return new FeatureFlag(tenantId, code, enabled, description);
    }

    /** 是否为平台级配置。 */
    public boolean isPlatformLevel() {
        return tenantId == PLATFORM_TENANT_ID;
    }
}
