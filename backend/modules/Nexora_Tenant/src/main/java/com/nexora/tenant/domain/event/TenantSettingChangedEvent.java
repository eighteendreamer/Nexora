package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户配置变更事件。
 *
 * <p>{@code oldValue} / {@code newValue} 可能为空（新增或删除配置）。
 *
 * <p><strong>禁止在事件中携带 Secrets</strong>（实施文档 §57）：
 * 本模块的配置表本就不允许存放敏感信息，此处再加一道约定，防止未来误用。
 *
 * @param tenantId   租户标识
 * @param key        配置键
 * @param oldValue   变更前的值，新增时为 {@code null}
 * @param newValue   变更后的值，删除时为 {@code null}
 * @param occurredAt 发生时间
 */
public record TenantSettingChangedEvent(
        long tenantId, String key, String oldValue, String newValue, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @param oldValue 变更前的值
     * @param newValue 变更后的值
     * @return 配置变更事件
     */
    public static TenantSettingChangedEvent of(
            long tenantId, String key, String oldValue, String newValue) {
        return new TenantSettingChangedEvent(tenantId, key, oldValue, newValue, Instant.now());
    }
}
