package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.InvitationAcceptedEvent;
import com.nexora.organization.domain.event.InvitationRevokedEvent;
import com.nexora.organization.domain.event.InvitationSentEvent;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 企业邀请聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §7 与 {@code 03-database-design.md} §3.8。
 * 邀请是独立聚合（设计决策 D16）而非并入 {@link Employee}：它是「有状态、有有效期、
 * 需防重放」的流程对象，生命周期与档案不同。
 *
 * <p><strong>令牌不得进入事件</strong>（{@code 06-event-contract.md} §2.6）：
 * 事件会被日志与审计记录，写入即泄露。
 *
 * <p>过期按 {@code expiresAt} <strong>惰性判定</strong>，不写回 {@code EXPIRED} 状态：
 * 为「什么都没发生」而写库既无收益，也会与「谁触发」这一问题纠缠不清。
 * {@link InvitationStatus#EXPIRED} 保留给后续按需清理的批处理使用。
 */
public class OrganizationInvitation {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private final Long employeeId;
    private final Email email;
    private final String token;
    private InvitationStatus status;
    private final Instant expiresAt;
    private Instant acceptedAt;
    private final String invitedBy;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private OrganizationInvitation(
            Long id,
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Email email,
            String token,
            InvitationStatus status,
            Instant expiresAt,
            Instant acceptedAt,
            String invitedBy,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.employeeId = employeeId;
        this.email = Objects.requireNonNull(email, "被邀请人邮箱不能为空");
        this.token = requireToken(token);
        this.status = Objects.requireNonNull(status, "邀请状态不能为空");
        this.expiresAt = Objects.requireNonNull(expiresAt, "过期时间不能为空");
        this.acceptedAt = acceptedAt;
        this.invitedBy = Objects.requireNonNull(invitedBy, "邀请人不能为空");
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 发出邀请。
     *
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeId     关联的员工档案标识，可为 {@code null}（允许先邀请再补档案）
     * @param email          被邀请人邮箱
     * @param token          邀请令牌，必须由调用方以足够熵的随机值生成
     * @param expiresInDays  有效期天数，必须为正数
     * @param invitedBy      邀请人
     * @return 新建的邀请聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static OrganizationInvitation create(
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Email email,
            String token,
            int expiresInDays,
            String invitedBy) {
        if (expiresInDays <= 0) {
            throw new IllegalArgumentException("邀请有效期必须为正数，实际为 " + expiresInDays);
        }
        Instant now = Instant.now();
        OrganizationInvitation invitation = new OrganizationInvitation(
                null,
                tenantId,
                organizationId,
                employeeId,
                email,
                token,
                InvitationStatus.PENDING,
                now.plus(expiresInDays, ChronoUnit.DAYS),
                null,
                invitedBy,
                now,
                invitedBy,
                now,
                invitedBy);
        // 事件刻意不携带令牌（§2.6）
        invitation.domainEvents.add(InvitationSentEvent.of(
                tenantId, organizationId, 0L, email.value()));
        return invitation;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id             主键
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeId     关联员工标识，可为 {@code null}
     * @param email          被邀请人邮箱
     * @param token          邀请令牌
     * @param status         状态
     * @param expiresAt      过期时间
     * @param acceptedAt     接受时间，可为 {@code null}
     * @param invitedBy      邀请人
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 恢复后的邀请聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static OrganizationInvitation rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Email email,
            String token,
            InvitationStatus status,
            Instant expiresAt,
            Instant acceptedAt,
            String invitedBy,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new OrganizationInvitation(
                id,
                tenantId,
                organizationId,
                employeeId,
                email,
                token,
                status,
                expiresAt,
                acceptedAt,
                invitedBy,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 接受邀请。仅允许 {@code PENDING -> ACCEPTED}。
     *
     * @param userId     接受邀请的账号标识，由 M03 IAM 提供
     * @param operatorId 操作人
     * @throws NexoraException 邀请已被接受、已被撤销或已过期
     */
    public void accept(String userId, String operatorId) {
        assertPending();
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("账号标识不能为空");
        }
        this.status = InvitationStatus.ACCEPTED;
        this.acceptedAt = Instant.now();
        touch(operatorId);
        domainEvents.add(InvitationAcceptedEvent.of(
                tenantId, organizationId, requireId(), employeeId, userId.trim()));
    }

    /**
     * 撤销邀请。仅允许 {@code PENDING -> REVOKED}。
     *
     * @param operatorId 操作人
     * @throws NexoraException 邀请已被接受或已被撤销
     */
    public void revoke(String operatorId) {
        assertPending();
        this.status = InvitationStatus.REVOKED;
        touch(operatorId);
        domainEvents.add(InvitationRevokedEvent.of(tenantId, organizationId, requireId()));
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 邀请是否已过期（按 {@code expiresAt} 惰性判定）。
     *
     * @return 已过期返回 {@code true}
     */
    public boolean isExpired() {
        return expiresAt.isBefore(Instant.now());
    }

    /**
     * 是否仍待接受。
     *
     * @return 状态为 {@code PENDING} 返回 {@code true}
     */
    public boolean isPending() {
        return status == InvitationStatus.PENDING;
    }

    /**
     * 取出并清空已收集的领域事件。
     *
     * @return 不可变的领域事件列表
     */
    public List<Object> pullDomainEvents() {
        List<Object> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /**
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实邀请标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof InvitationSentEvent sent && sent.invitationId() == 0L) {
                domainEvents.set(
                        i,
                        InvitationSentEvent.of(
                                sent.tenantId(),
                                sent.organizationId(),
                                id,
                                sent.email()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private void assertPending() {
        if (status == InvitationStatus.ACCEPTED) {
            throw new NexoraException(
                    OrganizationErrorCode.INVITATION_ALREADY_ACCEPTED,
                    "邀请 " + id + " 已被接受，无法再次处理");
        }
        if (status == InvitationStatus.REVOKED) {
            throw new NexoraException(
                    OrganizationErrorCode.INVITATION_REVOKED, "邀请 " + id + " 已被撤销");
        }
        if (status != InvitationStatus.PENDING || isExpired()) {
            throw new NexoraException(
                    OrganizationErrorCode.INVITATION_EXPIRED,
                    "邀请 " + id + " 已过期，请重新发起邀请");
        }
    }

    private static String requireToken(String token) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("邀请令牌不能为空");
        }
        String normalized = token.trim();
        if (normalized.length() > 64) {
            throw new IllegalArgumentException("邀请令牌长度不能超过 64，实际为 " + normalized.length());
        }
        return normalized;
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("邀请尚未持久化，无法产生带标识的领域事件");
        }
        return id;
    }

    private void touch(String operatorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
    }

    // ---------------------------------------------------------------- 访问器

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public Long getOrganizationId() {
        return organizationId;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public Email getEmail() {
        return email;
    }

    public String getToken() {
        return token;
    }

    public InvitationStatus getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }

    public String getInvitedBy() {
        return invitedBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @return 已收集但未发布的领域事件（只读视图，测试用）。 */
    public List<Object> peekDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }
}
