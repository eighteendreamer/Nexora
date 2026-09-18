package com.nexora.audit.domain.service;

import com.nexora.audit.domain.model.AuditAction;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.model.AuditDetail;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditNormalization;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.audit.domain.model.AuditTenant;
import com.nexora.core.audit.AuditEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * 记录归一（领域服务）：把上游的 {@link AuditEvent} 变成可落库的 {@link AuditLog}。
 *
 * <p>{@code AuditEventPublisher#publish} 的契约是<strong>不得抛异常影响主流程</strong>，
 * 因此本类的所有校验都必须「归一 + 告警」而不是「抛异常」
 * （{@code 02-domain-model.md} §7.3）。
 *
 * <p><strong>为什么归一动作要被枚举出来而不是静默处理</strong>：
 * 归一保证了不丢记录（正确），但如果没人知道发生了归一，
 * 上游的坏数据就会长期存在，最终审计质量整体下降。
 * 每个归一动作都对应一个指标（见 {@link AuditNormalization}）。
 *
 * <p><strong>为什么归一放在落库时而不是调用时</strong>：
 * 调用点（{@code CommandSupport.audit}）位于业务命令服务里，
 * 它拿不到 IP / UA / traceId，也不该为审计的字段完整性负责。
 * 落库时仍在同一请求线程、已过拦截器，是唯一能同时拿到
 * 「事件载荷」与「运行期上下文」的位置（{@code 01-module-design.md} §5.4）。
 */
public final class AuditRecordNormalizer {

    /** 资源类型为空时的归一名。 */
    public static final String UNKNOWN_RESOURCE_TYPE = "unknown";

    /**
     * 允许的「未来时间」容差。
     *
     * <p>超过它说明应用节点时钟明显错乱（或上游传了构造出来的时间），
     * 此时改写为当前时间并计数——直接写入未来时间会让记录落到未来的分区里，
     * 在「最近 7 天」这类查询中永远看不到。
     */
    private static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);

    private AuditRecordNormalizer() {
    }

    /**
     * 归一结果。
     *
     * @param log     可落库的审计记录
     * @param applied 发生过的归一动作集合
     */
    public record Normalized(AuditLog log, Set<AuditNormalization> applied) {

        /**
         * 是否发生过归一。
         *
         * @return 发生过返回 {@code true}
         */
        public boolean changed() {
            return !applied.isEmpty();
        }
    }

    /**
     * 归一一条审计事件。
     *
     * @param event   审计事件
     * @param context 运行期上下文，可空（按非 HTTP 场景处理）
     * @param now     当前时间（显式传入以便测试）
     * @return 归一结果
     */
    public static Normalized normalize(AuditEvent event, AuditCallContext context, Instant now) {
        AuditCallContext effective = context == null ? AuditCallContext.NON_HTTP : context;
        EnumSet<AuditNormalization> applied = EnumSet.noneOf(AuditNormalization.class);

        Instant occurredAt = normalizeOccurredAt(event.occurredAt(), now, applied);

        AuditTenant tenant = AuditTenant.normalize(event.tenantId());
        if (!tenant.resolved()) {
            applied.add(AuditNormalization.TENANT_UNRESOLVED);
        }

        // action 也过一遍脱敏：上游可能把「动作 + 参数」拼在一起传过来。
        // 这是一层廉价的结构性保险（02-domain-model.md §7.1.3）
        SensitiveValueRedactor.Result actionText = SensitiveValueRedactor.redact(event.action());
        if (actionText.redacted()) {
            applied.add(AuditNormalization.DETAIL_REDACTED);
        }
        AuditAction action = AuditAction.of(actionText.value());
        if (!action.valid()) {
            applied.add(AuditNormalization.ACTION_INVALID);
        }

        ActorResolver.Actor actor = ActorResolver.resolve(event.operatorId(), effective);

        String resourceType = blankToUnknown(event.resourceType(), applied);

        SensitiveValueRedactor.Result resourceId = SensitiveValueRedactor.redact(event.resourceId());
        if (resourceId.redacted()) {
            applied.add(AuditNormalization.DETAIL_REDACTED);
        }

        AuditDetail detail = normalizeDetail(event.detail(), applied);
        String userAgent = normalizeUserAgent(effective.userAgent(), applied);

        AuditResult result = event.success() ? AuditResult.SUCCEEDED : AuditResult.FAILED;

        AuditLog log = AuditLog.append(
                occurredAt,
                tenant.id(),
                actor.type(),
                actor.operatorId(),
                action,
                resourceType,
                emptyToNull(resourceId.value()),
                result,
                event.highRisk(),
                detail,
                effective.clientIp(),
                userAgent,
                emptyToNull(effective.traceId()));
        return new Normalized(log, Set.copyOf(applied));
    }

    private static Instant normalizeOccurredAt(
            Instant raw, Instant now, EnumSet<AuditNormalization> applied) {
        if (raw == null) {
            applied.add(AuditNormalization.OCCURRED_AT_MISSING);
            return now;
        }
        if (raw.isAfter(now.plus(FUTURE_TOLERANCE))) {
            applied.add(AuditNormalization.OCCURRED_AT_FUTURE);
            return now;
        }
        return raw;
    }

    private static String blankToUnknown(String raw, EnumSet<AuditNormalization> applied) {
        if (raw == null || raw.isBlank()) {
            applied.add(AuditNormalization.RESOURCE_TYPE_MISSING);
            return UNKNOWN_RESOURCE_TYPE;
        }
        return raw.trim();
    }

    private static AuditDetail normalizeDetail(
            String raw, EnumSet<AuditNormalization> applied) {
        if (raw == null) {
            return AuditDetail.EMPTY;
        }
        SensitiveValueRedactor.Result redacted = SensitiveValueRedactor.redact(raw);
        if (redacted.redacted()) {
            applied.add(AuditNormalization.DETAIL_REDACTED);
        }
        String text = redacted.value();
        boolean truncated = false;
        if (text.length() > AuditDetail.MAX_LENGTH) {
            // 截断而不是拒绝：拒绝即丢记录，与「不丢」标准冲突（决策 D28）
            text = text.substring(0, AuditDetail.MAX_LENGTH);
            truncated = true;
            applied.add(AuditNormalization.DETAIL_TRUNCATED);
        }
        return new AuditDetail(text, truncated, redacted.redacted());
    }

    private static String normalizeUserAgent(
            String raw, EnumSet<AuditNormalization> applied) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        SensitiveValueRedactor.Result redacted = SensitiveValueRedactor.redact(raw);
        if (redacted.redacted()) {
            applied.add(AuditNormalization.DETAIL_REDACTED);
        }
        String text = redacted.value();
        if (text.length() > AuditLog.MAX_USER_AGENT_LENGTH) {
            text = text.substring(0, AuditLog.MAX_USER_AGENT_LENGTH);
            applied.add(AuditNormalization.USER_AGENT_TRUNCATED);
        }
        return text;
    }

    private static String emptyToNull(String raw) {
        return raw == null || raw.isEmpty() ? null : raw;
    }
}
