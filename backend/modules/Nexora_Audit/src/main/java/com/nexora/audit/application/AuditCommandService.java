package com.nexora.audit.application;

import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.event.AuditWriteFailedEvent;
import com.nexora.audit.domain.event.HighRiskOperationRecordedEvent;
import com.nexora.audit.domain.model.AuditCallContext;
import com.nexora.audit.domain.repository.AuditLogRepository;
import com.nexora.audit.domain.service.AuditRecordNormalizer;
import com.nexora.core.audit.AuditEvent;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计写入。
 *
 * <p>本类是「业务发生 → 审计落库」的唯一入口。设计要点（见
 * {@code 01-module-design.md} §4.1）：
 *
 * <p><strong>1. 独立事务（{@code REQUIRES_NEW}）</strong>
 * 审计不能随业务回滚消失。最典型的场景是登录失败：{@code AuthCommandService.login()}
 * 记录审计后**抛异常回滚**，若共事务，「登录失败审计」会跟着一起消失——
 * 而它恰恰是审计最需要留下的记录之一。因此这里开独立事务。
 *
 * <p><strong>2. 代价要说清：嵌套期间同一线程占 2 条连接</strong>
 * Spring 的 {@code REQUIRES_NEW} 会**挂起**外层事务，但挂起**不等于归还**——
 * 外层事务在挂起期间仍持有自己的连接，内层再从池里取一条。
 * 连接池容量必须按「业务峰值 + 审计峰值」核算，详见
 * {@code 01-module-design.md} §4.1.5。
 *
 * <p><strong>3. 审计失败不能拖垮业务</strong>
 * 落库失败时只记错误日志 + 发 {@code AuditWriteFailedEvent}，**不向外抛异常**。
 * 审计不该成为业务可用性的单点（与 AGENTS.md「不因缓存故障导致业务不可用」同理）。
 * 代价是会出现「业务成功但审计缺失」，这个偏差方向是刻意的：
 * 审计缺失可事后从应用日志补证，业务失败却无法挽回。
 *
 * <p><strong>降级通道的局限（必须知道）</strong>：落库失败时当前事务已被标记回滚，
 * 因此 {@code AuditWriteFailedEvent} 的监听方**不能**用
 * {@code @TransactionalEventListener(AFTER_COMMIT)}——它永远不会触发。
 * 需要消费该事件的一方请用普通 {@code @EventListener}。
 */
@Service
public class AuditCommandService {

    private static final Logger log = LoggerFactory.getLogger("NEXORA_AUDIT");

    private final AuditLogRepository auditLogRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AuditCommandService(
            AuditLogRepository auditLogRepository, ApplicationEventPublisher eventPublisher) {
        this.auditLogRepository = auditLogRepository;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 记录一条审计。
     *
     * <p>本方法**不会抛出异常**：任何失败都降级为日志与事件，避免影响调用方业务。
     *
     * @param event   审计事件（由各模块的 {@code CommandSupport.audit} 发出）
     * @param context 调用上下文（操作人、客户端 IP、TraceId 等）
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditEvent event, AuditCallContext context) {
        Instant now = Instant.now();

        AuditRecordNormalizer.Normalized normalized;
        try {
            normalized = AuditRecordNormalizer.normalize(event, context, now);
        } catch (NexoraException ex) {
            // 归一化失败说明这条审计本身不合法（动作名非法、明细超长等），
            // 属于上游调用方的问题，同样不能影响业务
            degrade(event, "归一化失败：" + ex.getMessage());
            return;
        }

        try {
            auditLogRepository.append(normalized.log());
        } catch (DataAccessException ex) {
            degrade(event, "落库失败：" + ex.getMessage());
            return;
        }

        // ⚠️ 高危操作实时告警（`06-event-contract.md` §4.1）：
        //    契约写明订阅方是 M20（通知）与 M12（监控），而此前**这个事件从未被发布**
        //    —— 事件类定义了、契约定义了用途，但零发布零订阅（2026-10-25 实测）。
        //    `MEMORY.md` 4.13：事件的价值取决于「订阅方存在」，而**没有发布方时订阅方也无从存在**。
        //    ⚠️ 只在**落库成功**后发：告警的前提是「审计里确实有这条记录」。
        AuditLog appended = normalized.log();
        if (appended.highRisk()) {
            // ⚠️ 用构造器而不是造一个 `of(...)` 工厂 —— 该 record **没有静态工厂**
            //    （与 `AuditWriteFailedEvent` 同款；`MEMORY.md` 1.6：别凭记忆造 API）。
            eventPublisher.publishEvent(new HighRiskOperationRecordedEvent(
                    appended.tenantId(),
                    appended.operatorId(),
                    appended.action().value(),
                    appended.resourceType(),
                    appended.resourceId(),
                    appended.result(),
                    Instant.now()));
        }

        if (normalized.changed()) {
            // 归一化改写过内容（截断、脱敏、补上下文），留痕以便排查「审计里为什么没有原值」
            log.info(
                    "审计写入前已归一化：action={} tenantId={} 处理项={}",
                    event.action(),
                    event.tenantId(),
                    normalized.applied());
        }
    }

    /**
     * 降级处理：记错误日志并发事件，绝不向外抛。
     *
     * @param event  原始审计事件
     * @param reason 失败原因
     */
    private void degrade(AuditEvent event, String reason) {
        log.error(
                "审计写入失败，已降级（业务不受影响）：action={} tenantId={} resourceType={} 原因={}",
                event.action(),
                event.tenantId(),
                event.resourceType(),
                reason);
        eventPublisher.publishEvent(
                new AuditWriteFailedEvent(
                        event.action(),
                        event.resourceType(),
                        parseTenantId(event.tenantId()),
                        reason,
                        Instant.now()));
    }

    /**
     * 解析租户标识。
     *
     * <p>{@code AuditEvent.tenantId} 是字符串（Core 的契约，允许平台级事件不带租户），
     * 无法解析时按平台级（{@code 0}）处理——审计宁可归类到平台级，也不要因为
     * 一个脏数据把整条记录丢掉。
     *
     * @param rawTenantId 原始租户标识
     * @return 租户标识
     */
    private static long parseTenantId(String rawTenantId) {
        if (rawTenantId == null || rawTenantId.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(rawTenantId.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }
}
