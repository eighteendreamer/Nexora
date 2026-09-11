package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户禁用事件（ACTIVE -&gt; DISABLED）。
 *
 * <p>影响面最大的事件：订阅方需停止该租户的所有后台活动
 * （M10 断开 Agent、M12 停止采集、M14 停止流水线调度），
 * 否则会出现「已禁用租户仍在跑任务」的状态不一致。
 *
 * @param tenantId   租户标识
 * @param reason     禁用原因
 * @param occurredAt 发生时间
 */
public record TenantDisabledEvent(long tenantId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param reason   原因
     * @return 租户禁用事件
     */
    public static TenantDisabledEvent of(long tenantId, String reason) {
        return new TenantDisabledEvent(tenantId, reason, Instant.now());
    }
}
