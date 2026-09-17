package com.nexora.system.domain.event;

import java.time.Instant;

/**
 * 功能开关变更事件。
 *
 * <p>订阅方：本模块（失效缓存）、M05 Audit。
 *
 * <p>{@code enabled} 是<strong>本次写入的配置值</strong>，不是最终是否生效：
 * 平台硬关（平台级 {@code enabled = false}）时租户配置为 {@code true} 也不生效。
 * 判定最终结果必须走 {@code ConfigResolver#resolveFlag}，订阅方不得自行按
 * 「租户优先」合并——那会让平台失去紧急关停能力。
 *
 * @param tenantId   租户标识，{@code 0} 表示平台默认
 * @param code       开关编码
 * @param enabled    本次写入的配置值
 * @param occurredAt 发生时间
 */
public record FeatureFlagChangedEvent(
        long tenantId, String code, boolean enabled, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param code     开关编码
     * @param enabled  本次写入的配置值
     * @return 功能开关变更事件
     */
    public static FeatureFlagChangedEvent of(long tenantId, String code, boolean enabled) {
        return new FeatureFlagChangedEvent(tenantId, code, enabled, Instant.now());
    }
}
