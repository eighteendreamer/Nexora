package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户归档事件（终态）。
 *
 * <p>本事件<strong>不触发数据物理删除</strong>。归档只标记状态，
 * 数据清理是独立的、需人工审批的运维流程（实施文档 §58）。
 *
 * @param tenantId   租户标识
 * @param reason     归档原因
 * @param occurredAt 发生时间
 */
public record TenantArchivedEvent(long tenantId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param reason   原因
     * @return 租户归档事件
     */
    public static TenantArchivedEvent of(long tenantId, String reason) {
        return new TenantArchivedEvent(tenantId, reason, Instant.now());
    }
}
