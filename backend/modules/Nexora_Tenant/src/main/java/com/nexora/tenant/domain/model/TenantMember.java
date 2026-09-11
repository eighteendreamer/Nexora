package com.nexora.tenant.domain.model;

import com.nexora.tenant.domain.event.TenantMemberAddedEvent;
import com.nexora.tenant.domain.event.TenantMemberRemovedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 租户成员聚合。
 *
 * <p>对应 {@code 02-domain-model.md} §3。只存 {@code userId} 标识，
 * 不建立到 Nexora_IAM 用户表的外键——跨模块外键会把两个模块的数据库变更
 * 耦合成一次原子 DDL（实施文档 §4.2 禁止跨模块 Entity 引用）。
 *
 * <p>「租户至少保留一个所有者」这一不变式需要跨多条记录校验，
 * 由领域服务 {@code TenantOwnershipPolicy} 承担，不在本聚合内实现。
 */
public class TenantMember {

    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final String userId;
    private MemberType memberType;
    private MemberStatus status;
    private Instant joinedAt;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private TenantMember(
            Long id,
            Long tenantId,
            String userId,
            MemberType memberType,
            MemberStatus status,
            Instant joinedAt,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.userId = requireUserId(userId);
        this.memberType = Objects.requireNonNull(memberType, "成员类型不能为空");
        this.status = Objects.requireNonNull(status, "成员状态不能为空");
        this.joinedAt = joinedAt;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 新增成员。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param memberType 成员类型
     * @param operatorId 操作人
     * @return 成员聚合
     */
    public static TenantMember create(
            Long tenantId, String userId, MemberType memberType, String operatorId) {
        Instant now = Instant.now();
        TenantMember member = new TenantMember(
                null, tenantId, userId, memberType, MemberStatus.ACTIVE, now, now, operatorId, now, operatorId);
        member.domainEvents.add(
                TenantMemberAddedEvent.of(tenantId, member.userId, memberType.name()));
        return member;
    }

    /**
     * 从持久化数据恢复。
     *
     * @param id         主键
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param memberType 成员类型
     * @param status     成员状态
     * @param joinedAt   加入时间
     * @param createdAt  创建时间
     * @param createdBy  创建人
     * @param updatedAt  更新时间
     * @param updatedBy  更新人
     * @return 成员聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static TenantMember rehydrate(
            Long id,
            Long tenantId,
            String userId,
            MemberType memberType,
            MemberStatus status,
            Instant joinedAt,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new TenantMember(
                id, tenantId, userId, memberType, status, joinedAt, createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 修改成员类型。已是该类型时不产生事件。
     *
     * @param newType    新类型
     * @param operatorId 操作人
     */
    public void changeType(MemberType newType, String operatorId) {
        assertActive("修改成员类型");
        Objects.requireNonNull(newType, "成员类型不能为空");
        if (this.memberType == newType) {
            return;
        }
        this.memberType = newType;
        touch(operatorId);
    }

    /**
     * 移除成员（软删除，保留归属历史）。
     *
     * @param reason     移除原因
     * @param operatorId 操作人
     */
    public void remove(String reason, String operatorId) {
        assertActive("移除成员");
        this.status = MemberStatus.REMOVED;
        touch(operatorId);
        domainEvents.add(TenantMemberRemovedEvent.of(tenantId, userId, reason));
    }

    /**
     * 恢复已移除的成员（重新加入时复用同一行记录）。
     *
     * @param memberType 恢复后的成员类型
     * @param operatorId 操作人
     */
    public void restore(MemberType memberType, String operatorId) {
        Objects.requireNonNull(memberType, "成员类型不能为空");
        if (this.status == MemberStatus.ACTIVE) {
            throw new IllegalStateException("成员 " + userId + " 已处于生效状态，无需恢复");
        }
        this.status = MemberStatus.ACTIVE;
        this.memberType = memberType;
        this.joinedAt = Instant.now();
        touch(operatorId);
        domainEvents.add(TenantMemberAddedEvent.of(tenantId, userId, memberType.name()));
    }

    /**
     * 取出并清空已收集的领域事件。
     *
     * @return 领域事件列表
     */
    public List<Object> pullDomainEvents() {
        List<Object> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /**
     * 回填主键。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
    }

    /** @return 成员是否生效中。 */
    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    /** @return 是否为所有者。 */
    public boolean isOwner() {
        return memberType == MemberType.OWNER;
    }

    private void assertActive(String action) {
        if (status != MemberStatus.ACTIVE) {
            throw new IllegalStateException(
                    "成员 " + userId + " 当前状态为 " + status + "，无法执行：" + action);
        }
    }

    private void touch(String operatorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
    }

    private static String requireUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("用户标识不能为空");
        }
        return userId.trim();
    }

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public String getUserId() {
        return userId;
    }

    public MemberType getMemberType() {
        return memberType;
    }

    public MemberStatus getStatus() {
        return status;
    }

    public Instant getJoinedAt() {
        return joinedAt;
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
}
