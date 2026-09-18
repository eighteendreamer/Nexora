package com.nexora.audit.adapter.input.web.dto;

import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.AuditResult;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

/**
 * 导出审计数据的请求。
 *
 * <p>对应 {@code 04-api-contract.md} §7。过滤条件与列表查询一致，
 * 但**时间范围必填**且 {@code confirmed} 必须为 {@code true}。
 *
 * @param from         起始时间
 * @param to           结束时间
 * @param operatorId   操作人过滤，可空
 * @param action       动作过滤，可空
 * @param actionPrefix 动作前缀过滤，可空
 * @param resourceType 资源类型过滤，可空
 * @param resourceId   资源标识过滤，可空
 * @param result       结果过滤，可空
 * @param highRisk     是否只看高危，可空
 * @param actorType    调用方类型过滤，可空
 * @param traceId      链路标识过滤，可空
 * @param confirmed    是否已确认导出（必填）
 */
public record ExportAuditRequest(
        @NotNull Instant from,
        @NotNull Instant to,
        String operatorId,
        String action,
        String actionPrefix,
        String resourceType,
        String resourceId,
        AuditResult result,
        Boolean highRisk,
        ActorType actorType,
        String traceId,
        @NotNull Boolean confirmed) {

    /**
     * 转换为领域过滤条件。
     *
     * @return 过滤条件
     */
    public AuditLogQuery.Filter toFilter() {
        return new AuditLogQuery.Filter(
                operatorId, action, actionPrefix, resourceType, resourceId, result, highRisk,
                actorType, traceId);
    }
}
