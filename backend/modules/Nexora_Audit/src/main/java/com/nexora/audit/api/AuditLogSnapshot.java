package com.nexora.audit.api;

import com.nexora.audit.domain.model.AuditDetail;
import com.nexora.audit.domain.model.AuditLog;
import java.time.Instant;

/**
 * 审计记录快照（对外）。
 *
 * <p><strong>刻意不含 {@code clientIp} / {@code userAgent}</strong>：
 * 那两个字段是取证用的，只有审计模块自己的查询接口（受 {@code audit:log:view} 保护、
 * 且每次导出要二次确认）才该给。跨模块 Facade 的用途是「查业务对象的操作轨迹」，
 * 给 IP 与设备信息属于超出用途的过度暴露。
 *
 * @param id           审计标识
 * @param occurredAt   发生时间
 * @param tenantId     租户标识
 * @param actorType    调用方类型
 * @param operatorId   操作人标识
 * @param action       动作标识
 * @param resourceType 资源类型
 * @param resourceId   资源标识
 * @param result       结果
 * @param highRisk     是否高危
 * @param detail       说明（已脱敏）
 * @param createdAt    落库时间
 */
public record AuditLogSnapshot(
        long id,
        Instant occurredAt,
        long tenantId,
        String actorType,
        String operatorId,
        String action,
        String resourceType,
        String resourceId,
        String result,
        boolean highRisk,
        String detail,
        Instant createdAt) {

    /**
     * 由领域对象转换。
     *
     * @param log 审计记录
     * @return 快照
     */
    public static AuditLogSnapshot from(AuditLog log) {
        AuditDetail detail = log.detail();
        return new AuditLogSnapshot(
                log.id(),
                log.occurredAt(),
                log.tenantId(),
                log.actorType().name(),
                log.operatorId(),
                log.action().value(),
                log.resourceType(),
                log.resourceId(),
                log.result().name(),
                log.highRisk(),
                detail == null ? "" : detail.text(),
                log.createdAt());
    }
}
