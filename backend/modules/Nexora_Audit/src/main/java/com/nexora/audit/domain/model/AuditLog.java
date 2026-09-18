package com.nexora.audit.domain.model;

import com.nexora.audit.domain.AuditErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Objects;

/**
 * 审计记录（聚合根，**不可变**）。
 *
 * <p>本模块交付的是「对业务能力的不可否认记录」，它的正确性标准不是「查询快」，
 * 而是三条（{@code 01-module-design.md} §1）：<strong>不丢 / 不改 / 不串</strong>。
 * 本聚合是不可变性的第一层实现。
 *
 * <p><strong>没有任何修改方法</strong>：只有一个静态工厂 {@link #append}，没有 setter、
 * 没有 {@code update*}。不可变性靠「没有方法」保证，而不是靠「约定不要调用」——
 * 这条路径一旦存在，迟早会被某个「数据修正」需求调用。
 *
 * <p><strong>{@code occurredAt} 与 {@code createdAt} 必须都保留</strong>：
 * 前者是「动作发生」的时刻（分区键 + 检索排序键），后者是「记录写进库」的时刻。
 * 二者在降级重试、事件订阅延迟、跨进程场景下会差几秒到几分钟。
 * 合并的后果是「22:00:03 发生的登录失败、22:00:47 才落库」被显示成 22:00:47，
 * 排障时与业务日志对齐就会<strong>对不上</strong>，表现为「审计里没有这条记录」。
 *
 * @param id           主键，未落库时为 {@code null}
 * @param occurredAt   事件发生时间（分区键）
 * @param createdAt    落库时间；未落库时为 {@code null}，由数据库 {@code now()} 填充
 * @param tenantId     租户标识，{@code 0} 表示平台级
 * @param actorType    操作主体类型
 * @param operatorId   操作人标识；{@code ANONYMOUS} / {@code SYSTEM} 允许为空
 * @param action       动作标识
 * @param resourceType 资源类型
 * @param resourceId   资源标识，已脱敏
 * @param result       结果三态
 * @param highRisk     是否高危操作
 * @param detail       说明，已脱敏 + 已截断
 * @param clientIp     客户端 IP，非 HTTP 触发为空
 * @param userAgent    User-Agent，已截断
 * @param traceId      链路标识
 */
public record AuditLog(
        Long id,
        Instant occurredAt,
        Instant createdAt,
        long tenantId,
        ActorType actorType,
        String operatorId,
        AuditAction action,
        String resourceType,
        String resourceId,
        AuditResult result,
        boolean highRisk,
        AuditDetail detail,
        ClientIp clientIp,
        String userAgent,
        String traceId) {

    /** User-Agent 与 {@code audit_log.user_agent varchar(512)} 一致。 */
    public static final int MAX_USER_AGENT_LENGTH = 512;

    /**
     * 构造审计记录并校验不变式。
     *
     * <p>这里的校验是<strong>第三层防线</strong>（第一层是归一、第二层是值对象构造，
     * 第四层是数据库 CHECK）。它会抛异常——但那不违反「{@code publish} 不得抛异常」：
     * 抛出后由写入适配器捕获并降级为「日志 + 指标 + {@code AuditWriteFailedEvent}」，
     * 即「丢一条 + 立刻告警」，比静默存下一条坏记录正确得多。
     *
     * @throws NexoraException 不满足不变式
     */
    public AuditLog {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
        Objects.requireNonNull(action, "动作标识不能为空");
        Objects.requireNonNull(actorType, "操作主体类型不能为空");
        Objects.requireNonNull(result, "审计结果不能为空");
        detail = detail == null ? AuditDetail.EMPTY : detail;

        if (tenantId < 0) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_TENANT_INVALID, "租户标识不能为负：" + tenantId);
        }
        // 与库层 ck_audit_log_operator_required 同一语义：
        // USER / AGENT 必须有操作人；SYSTEM / ANONYMOUS 允许没有（**不编造操作人**）
        if (operatorId == null && actorType != ActorType.SYSTEM && actorType != ActorType.ANONYMOUS) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_RECORD_INVALID,
                    actorType + " 类型必须有操作人，不能为空");
        }
        if (userAgent != null && userAgent.length() > MAX_USER_AGENT_LENGTH) {
            throw new NexoraException(
                    AuditErrorCode.AUDIT_RECORD_INVALID,
                    "User-Agent 长度 " + userAgent.length() + " 超过上限 " + MAX_USER_AGENT_LENGTH);
        }
    }

    /**
     * 追加一条审计记录（本聚合<strong>唯一</strong>的创建入口）。
     *
     * <p>{@code id} 与 {@code createdAt} 刻意留空：前者由 {@code bigserial} 生成，
     * 后者由数据库 {@code now()} 填充。这保证 {@code createdAt} 是<strong>数据库节点的时钟</strong>，
     * 与 {@code occurredAt}（应用节点时钟）形成跨机比较——
     * 这正是 {@code ck_audit_log_time_order} 想拦住的场景。
     *
     * @param occurredAt   事件发生时间
     * @param tenantId     租户标识
     * @param actorType    操作主体类型
     * @param operatorId   操作人标识
     * @param action       动作标识
     * @param resourceType 资源类型
     * @param resourceId   资源标识
     * @param result       结果三态
     * @param highRisk     是否高危
     * @param detail       说明
     * @param clientIp     客户端 IP
     * @param userAgent    User-Agent
     * @param traceId      链路标识
     * @return 待落库的审计记录
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static AuditLog append(
            Instant occurredAt,
            long tenantId,
            ActorType actorType,
            String operatorId,
            AuditAction action,
            String resourceType,
            String resourceId,
            AuditResult result,
            boolean highRisk,
            AuditDetail detail,
            ClientIp clientIp,
            String userAgent,
            String traceId) {
        return new AuditLog(
                null,
                occurredAt,
                null,
                tenantId,
                actorType,
                operatorId,
                action,
                resourceType,
                resourceId,
                result,
                highRisk,
                detail,
                clientIp,
                userAgent,
                traceId);
    }

    /**
     * 是否为平台级记录。
     *
     * @return 平台级返回 {@code true}
     */
    public boolean platform() {
        return tenantId == AuditTenant.PLATFORM;
    }
}
