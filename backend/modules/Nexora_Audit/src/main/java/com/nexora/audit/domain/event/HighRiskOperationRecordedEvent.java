package com.nexora.audit.domain.event;

import com.nexora.audit.domain.model.AuditResult;
import java.time.Instant;
import java.util.Objects;

/**
 * 高危操作已记录事件。
 *
 * <p>落库一条 {@code high_risk = true} 的审计记录后发布，供通知模块做实时告警。
 *
 * <p><strong>载荷刻意不含 {@code detail}</strong>（{@code 06-event-contract.md} §4.1）：
 * detail 是自由文本，可能被上游误塞入敏感值——这正是库层
 * {@code ck_audit_log_detail_no_secret} 要防的情况。告警只需要
 * 「谁在什么时候做了什么高危动作」；要看细节的走审计详情页，
 * 那里有权限校验，且文本已脱敏。
 *
 * <p><strong>{@code result} 必须在载荷里</strong>：{@code DENIED}（尝试但被拒绝）
 * 与 {@code SUCCEEDED}（执行成功）是完全不同的安全信号。只看 {@code action}
 * 无法区分「有人试图重启生产服务器但没权限」与「有人重启了生产服务器」。
 *
 * @param tenantId     租户标识，{@code 0} 表示平台级
 * @param operatorId   操作人标识；{@code SYSTEM} / {@code ANONYMOUS} 可能为空
 * @param action       动作标识
 * @param resourceType 资源类型
 * @param resourceId   资源标识，已脱敏
 * @param result       结果三态
 * @param occurredAt   事件发生时间
 */
public record HighRiskOperationRecordedEvent(
        long tenantId,
        String operatorId,
        String action,
        String resourceType,
        String resourceId,
        AuditResult result,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 必要字段为空
     */
    public HighRiskOperationRecordedEvent {
        Objects.requireNonNull(action, "动作标识不能为空");
        Objects.requireNonNull(resourceType, "资源类型不能为空");
        Objects.requireNonNull(result, "审计结果不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}
