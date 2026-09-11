package com.nexora.tenant.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.event.TenantActivatedEvent;
import com.nexora.tenant.domain.event.TenantArchivedEvent;
import com.nexora.tenant.domain.event.TenantCreatedEvent;
import com.nexora.tenant.domain.event.TenantDisabledEvent;
import com.nexora.tenant.domain.event.TenantRenamedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 租户聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §2。充血模型：状态字段不对外暴露 setter，
 * 所有状态变更必须经过行为方法，由聚合自身校验流转合法性
 * （AGENTS.md：同一规则、状态机只能有一个可信实现）。
 *
 * <p>领域事件由聚合收集，应用服务在持久化后统一发布，
 * 避免「事件先于数据落库」导致订阅方读到不一致状态。
 */
public class Tenant {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final TenantCode code;
    private TenantName name;
    private TenantStatus status;
    private Instant expiredAt;
    private long version;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private Tenant(
            Long id,
            TenantCode code,
            TenantName name,
            TenantStatus status,
            Instant expiredAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.code = Objects.requireNonNull(code, "租户编码不能为空");
        this.name = Objects.requireNonNull(name, "租户名称不能为空");
        this.status = Objects.requireNonNull(status, "租户状态不能为空");
        this.expiredAt = expiredAt;
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建租户。
     *
     * <p>创建后初始状态为 {@link TenantStatus#ACTIVE}（设计决策 D3）。
     *
     * @param code       租户编码
     * @param name       租户名称
     * @param expiredAt  到期时间，可为 {@code null} 表示不过期
     * @param operatorId 操作人
     * @return 新建的租户聚合
     */
    public static Tenant create(TenantCode code, TenantName name, Instant expiredAt, String operatorId) {
        Instant now = Instant.now();
        Tenant tenant = new Tenant(
                null, code, name, TenantStatus.ACTIVE, expiredAt, 0L, now, operatorId, now, operatorId);
        tenant.domainEvents.add(TenantCreatedEvent.of(0L, code.value(), name.value(), null));
        return tenant;
    }

    /**
     * 从持久化数据恢复聚合。
     *
     * <p>恢复过程不产生领域事件——事件只在状态真正发生变化时产生。
     *
     * @param id         主键
     * @param code       编码
     * @param name       名称
     * @param status     状态
     * @param expiredAt  到期时间
     * @param version    乐观锁版本
     * @param createdAt  创建时间
     * @param createdBy  创建人
     * @param updatedAt  更新时间
     * @param updatedBy  更新人
     * @return 恢复后的租户聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Tenant rehydrate(
            Long id,
            TenantCode code,
            TenantName name,
            TenantStatus status,
            Instant expiredAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new Tenant(
                id, code, name, status, expiredAt, version, createdAt, createdBy, updatedAt, updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 修改租户名称。编码不可修改。
     *
     * @param newName    新名称
     * @param operatorId 操作人
     */
    public void rename(TenantName newName, String operatorId) {
        assertNotArchived("修改租户名称");
        Objects.requireNonNull(newName, "租户名称不能为空");
        String oldName = this.name.value();
        if (oldName.equals(newName.value())) {
            return;
        }
        this.name = newName;
        touch(operatorId);
        domainEvents.add(TenantRenamedEvent.of(requireId(), oldName, newName.value()));
    }

    /**
     * 启用租户。仅允许 {@code DISABLED -> ACTIVE}。
     *
     * @param reason     启用原因
     * @param operatorId 操作人
     */
    public void activate(String reason, String operatorId) {
        assertNotArchived("启用租户");
        if (status != TenantStatus.DISABLED) {
            throw illegalTransition("启用", TenantStatus.DISABLED);
        }
        this.status = TenantStatus.ACTIVE;
        touch(operatorId);
        domainEvents.add(TenantActivatedEvent.of(requireId(), reason));
    }

    /**
     * 禁用租户。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * @param reason     禁用原因
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        assertNotArchived("禁用租户");
        if (status != TenantStatus.ACTIVE) {
            throw illegalTransition("禁用", TenantStatus.ACTIVE);
        }
        this.status = TenantStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(TenantDisabledEvent.of(requireId(), reason));
    }

    /**
     * 归档租户。允许 {@code ACTIVE} 或 {@code DISABLED -> ARCHIVED}，归档为终态。
     *
     * @param reason     归档原因
     * @param operatorId 操作人
     */
    public void archive(String reason, String operatorId) {
        assertNotArchived("归档租户");
        this.status = TenantStatus.ARCHIVED;
        touch(operatorId);
        domainEvents.add(TenantArchivedEvent.of(requireId(), reason));
    }

    /**
     * 续期。
     *
     * @param newExpiredAt 新的到期时间
     * @param operatorId   操作人
     */
    public void renew(Instant newExpiredAt, String operatorId) {
        assertNotArchived("续期");
        this.expiredAt = newExpiredAt;
        touch(operatorId);
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 租户当前是否可访问：状态为 {@code ACTIVE} 且未过期。
     *
     * @return 是否可访问
     */
    public boolean isAccessible() {
        return status == TenantStatus.ACTIVE && !isExpired();
    }

    /**
     * 是否已过期。
     *
     * @return 已过期返回 {@code true}；未设置到期时间返回 {@code false}
     */
    public boolean isExpired() {
        return expiredAt != null && expiredAt.isBefore(Instant.now());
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
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实租户标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        // 创建事件在持久化前收集，此时还没有主键，这里补齐
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof TenantCreatedEvent created && created.tenantId() == 0L) {
                domainEvents.set(
                        i,
                        TenantCreatedEvent.of(
                                id, created.code(), created.name(), created.ownerUserId()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private void assertNotArchived(String action) {
        if (status == TenantStatus.ARCHIVED) {
            throw new NexoraException(
                    TenantErrorCode.TENANT_ARCHIVED,
                    "租户 " + code.value() + " 已归档，无法执行：" + action);
        }
    }

    private NexoraException illegalTransition(String action, TenantStatus expected) {
        return new NexoraException(
                TenantErrorCode.ILLEGAL_STATUS_TRANSITION,
                "租户 " + code.value() + " 当前状态为 " + status
                        + "，执行「" + action + "」要求状态为 " + expected);
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("租户尚未持久化，无法产生带标识的领域事件");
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

    public TenantCode getCode() {
        return code;
    }

    public TenantName getName() {
        return name;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public Instant getExpiredAt() {
        return expiredAt;
    }

    public long getVersion() {
        return version;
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
