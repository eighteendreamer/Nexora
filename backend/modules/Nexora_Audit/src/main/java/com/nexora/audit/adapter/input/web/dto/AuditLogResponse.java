package com.nexora.audit.adapter.input.web.dto;

import com.nexora.audit.domain.model.AuditDetail;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.ClientIp;
import java.time.Instant;

/**
 * 审计记录响应。
 *
 * <p>与 {@code 04-api-contract.md} §3 对齐。刻意保留
 * {@code detailTruncated} 与 {@code detailRedacted} 两个标记：审计里看到的
 * 「明细」可能是被截断或脱敏后的内容，不标出来，读的人会以为这就是原值，
 * 从而基于不完整信息下结论。
 *
 * @param id              审计标识
 * @param occurredAt      发生时间
 * @param createdAt       落库时间
 * @param tenantId        租户标识，{@code 0} 表示平台级
 * @param actorType       调用方类型
 * @param operatorId      操作人标识
 * @param action          动作标识
 * @param resourceType    资源类型
 * @param resourceId      资源标识
 * @param result          结果
 * @param highRisk        是否高危操作
 * @param detail          说明文本
 * @param detailTruncated 说明是否被截断
 * @param detailRedacted  说明是否发生过脱敏替换
 * @param clientIp        客户端 IP
 * @param userAgent       客户端 UA
 * @param traceId         链路标识
 */
public record AuditLogResponse(
        Long id,
        Instant occurredAt,
        Instant createdAt,
        long tenantId,
        String actorType,
        String operatorId,
        String action,
        String resourceType,
        String resourceId,
        String result,
        boolean highRisk,
        String detail,
        boolean detailTruncated,
        boolean detailRedacted,
        String clientIp,
        String userAgent,
        String traceId) {

    /**
     * 由领域对象转换。
     *
     * @param log 审计记录
     * @return 响应
     */
    public static AuditLogResponse from(AuditLog log) {
        AuditDetail detail = log.detail();
        ClientIp ip = log.clientIp();
        return new AuditLogResponse(
                log.id(),
                log.occurredAt(),
                log.createdAt(),
                log.tenantId(),
                log.actorType().name(),
                log.operatorId(),
                log.action().value(),
                log.resourceType(),
                log.resourceId(),
                log.result().name(),
                log.highRisk(),
                detail == null ? "" : detail.text(),
                detail != null && detail.truncated(),
                detail != null && detail.redacted(),
                ip == null ? null : ip.value(),
                log.userAgent(),
                log.traceId());
    }
}
