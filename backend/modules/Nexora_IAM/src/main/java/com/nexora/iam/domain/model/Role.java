package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.event.RoleCreatedEvent;
import com.nexora.iam.domain.event.RoleUpdatedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 角色聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §3。三级作用域（平台 / 租户 / 企业），
 * 可继承父角色构成 DAG（禁止成环，由领域服务
 * {@code RoleInheritancePolicy} 校验）。
 *
 * <p><strong>内置角色</strong>（{@code builtIn = true}）：不可删除、不可改编码与作用域，
 * 但权限点<strong>可被裁剪</strong>（决策 D16）——平台管理员可能需要在特定部署里
 * 收紧 {@code PLATFORM_ADMIN} 的能力。
 *
 * <p>内置角色存放在 {@code tenant_id = 0}（平台保留），租户不各自复制一份：
 * 复制会让「同一编码在不同租户语义不同」成为可能，而内置角色是代码契约的一部分。
 */
public class Role {

    /** 平台保留租户标识：内置角色与平台级角色归属此处。 */
    public static final long PLATFORM_TENANT_ID = 0L;

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final RoleCode code;
    private RoleName name;
    private final RoleScope scope;
    private String description;
    private final boolean builtIn;
    private RoleStatus status;
    private long version;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private Role(
            Long id,
            Long tenantId,
            RoleCode code,
            RoleName name,
            RoleScope scope,
            String description,
            boolean builtIn,
            RoleStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.code = Objects.requireNonNull(code, "角色编码不能为空");
        this.name = Objects.requireNonNull(name, "角色名称不能为空");
        this.scope = Objects.requireNonNull(scope, "角色作用域不能为空");
        this.description = description;
        this.builtIn = builtIn;
        this.status = Objects.requireNonNull(status, "角色状态不能为空");
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 创建自定义角色。创建后初始状态为 {@link RoleStatus#ACTIVE}。
     *
     * @param tenantId    所属租户标识
     * @param code        角色编码，租户内唯一且创建后不可变
     * @param name        角色名称
     * @param scope       作用域
     * @param description 描述，可为 {@code null}
     * @param operatorId  操作人
     * @return 新建的角色聚合
     */
    public static Role create(
            Long tenantId,
            RoleCode code,
            RoleName name,
            RoleScope scope,
            String description,
            String operatorId) {
        return create(tenantId, code, name, scope, description, false, operatorId);
    }

    /**
     * 创建内置角色（平台保留租户下的模板角色）。
     *
     * @param code        角色编码
     * @param name        角色名称
     * @param scope       作用域
     * @param description 描述，可为 {@code null}
     * @param operatorId  操作人
     * @return 新建的内置角色聚合
     */
    public static Role createBuiltIn(
            RoleCode code, RoleName name, RoleScope scope, String description, String operatorId) {
        return create(PLATFORM_TENANT_ID, code, name, scope, description, true, operatorId);
    }

    /**
     * 为指定租户创建内置角色副本。
     *
     * <p>内置角色在平台保留租户（{@code tenant_id = 0}）下是<strong>模板</strong>；
     * 新租户创建时把模板复制一份到自己名下，之后租户可自行裁剪权限点
     * （{@code 05-permission-matrix.md} §3.2、决策 D16）。
     *
     * <p>之所以复制而不是直接引用平台模板：{@code iam_role} 的仓储查询都带
     * {@code tenantId}，若分配指向平台模板行，租户侧解析角色时会查不到，
     * 权限静默失效。
     *
     * @param tenantId    目标租户
     * @param code        角色编码
     * @param name        角色名称
     * @param scope       作用域
     * @param description 描述，可为 {@code null}
     * @param operatorId  操作人
     * @return 新建的内置角色聚合
     */
    public static Role createBuiltInForTenant(
            long tenantId,
            RoleCode code,
            RoleName name,
            RoleScope scope,
            String description,
            String operatorId) {
        return create(tenantId, code, name, scope, description, true, operatorId);
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    private static Role create(
            Long tenantId,
            RoleCode code,
            RoleName name,
            RoleScope scope,
            String description,
            boolean builtIn,
            String operatorId) {
        Instant now = Instant.now();
        Role role = new Role(
                null,
                tenantId,
                code,
                name,
                scope,
                description,
                builtIn,
                RoleStatus.ACTIVE,
                0L,
                now,
                operatorId,
                now,
                operatorId);
        role.domainEvents.add(RoleCreatedEvent.of(tenantId, 0L, code.value()));
        return role;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id          主键
     * @param tenantId    所属租户标识
     * @param code        角色编码
     * @param name        角色名称
     * @param scope       作用域
     * @param description 描述，可为 {@code null}
     * @param builtIn     是否内置角色
     * @param status      状态
     * @param version     乐观锁版本
     * @param createdAt   创建时间
     * @param createdBy   创建人
     * @param updatedAt   更新时间
     * @param updatedBy   更新人
     * @return 恢复后的角色聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Role rehydrate(
            Long id,
            Long tenantId,
            RoleCode code,
            RoleName name,
            RoleScope scope,
            String description,
            boolean builtIn,
            RoleStatus status,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new Role(
                id,
                tenantId,
                code,
                name,
                scope,
                description,
                builtIn,
                status,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 修改角色名称。
     *
     * @param newName    新名称
     * @param operatorId 操作人
     */
    public void rename(RoleName newName, String operatorId) {
        Objects.requireNonNull(newName, "角色名称不能为空");
        if (this.name.value().equals(newName.value())) {
            return;
        }
        this.name = newName;
        touch(operatorId);
        domainEvents.add(RoleUpdatedEvent.of(tenantId, requireId(), code.value()));
    }

    /**
     * 修改角色描述。
     *
     * @param newDescription 新描述，可为 {@code null}
     * @param operatorId     操作人
     */
    public void changeDescription(String newDescription, String operatorId) {
        if (Objects.equals(description, newDescription)) {
            return;
        }
        this.description = newDescription;
        touch(operatorId);
        domainEvents.add(RoleUpdatedEvent.of(tenantId, requireId(), code.value()));
    }

    /**
     * 禁用角色。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * @param operatorId 操作人
     */
    public void disable(String operatorId) {
        if (status == RoleStatus.DISABLED) {
            throw illegalTransition("禁用", "ACTIVE");
        }
        this.status = RoleStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(RoleUpdatedEvent.of(tenantId, requireId(), code.value()));
    }

    /**
     * 启用角色。仅允许 {@code DISABLED -> ACTIVE}。
     *
     * @param operatorId 操作人
     */
    public void enable(String operatorId) {
        if (status != RoleStatus.DISABLED) {
            throw illegalTransition("启用", "DISABLED");
        }
        this.status = RoleStatus.ACTIVE;
        touch(operatorId);
        domainEvents.add(RoleUpdatedEvent.of(tenantId, requireId(), code.value()));
    }

    // ---------------------------------------------------------------- 不变式

    /**
     * 断言角色可被删除。
     *
     * <p>「删除前必须无 {@code UserRole} 引用」由应用层查询仓储后校验，
     * 因为那跨越了聚合边界；本方法只承载聚合内的不变式。
     *
     * @throws NexoraException 内置角色
     */
    public void assertDeletable() {
        if (builtIn) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_BUILT_IN_IMMUTABLE,
                    "角色 " + code.value() + " 为内置角色，不可删除");
        }
    }

    /**
     * 断言编码与作用域可被修改。
     *
     * @throws NexoraException 内置角色
     */
    public void assertCodeAndScopeMutable() {
        if (builtIn) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_BUILT_IN_IMMUTABLE,
                    "角色 " + code.value() + " 为内置角色，不可修改编码与作用域");
        }
    }

    /**
     * 断言角色处于可用状态，否则拒绝授予与继承。
     *
     * @param action 被拒绝的动作描述
     * @throws NexoraException 角色已禁用
     */
    public void assertActive(String action) {
        if (status != RoleStatus.ACTIVE) {
            throw new NexoraException(
                    IamErrorCode.IAM_ILLEGAL_STATUS_TRANSITION,
                    "角色 " + code.value() + " 已禁用，无法执行：" + action);
        }
    }

    /**
     * 是否内置角色。
     *
     * @return 内置返回 {@code true}
     */
    public boolean isBuiltIn() {
        return builtIn;
    }

    /**
     * 是否平台级作用域。
     *
     * @return {@code PLATFORM} 作用域返回 {@code true}
     */
    public boolean isPlatformScope() {
        return scope == RoleScope.PLATFORM;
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
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实角色标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof RoleCreatedEvent created && created.roleId() == 0L) {
                domainEvents.set(
                        i,
                        RoleCreatedEvent.of(created.tenantId(), id, created.code()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private NexoraException illegalTransition(String action, String expected) {
        return new NexoraException(
                IamErrorCode.IAM_ILLEGAL_STATUS_TRANSITION,
                "角色 " + code.value() + " 当前状态为 " + status
                        + "，执行「" + action + "」要求状态为 " + expected);
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("角色尚未持久化，无法产生带标识的领域事件");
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

    public RoleCode getCode() {
        return code;
    }

    public RoleName getName() {
        return name;
    }

    public RoleScope getScope() {
        return scope;
    }

    public String getDescription() {
        return description;
    }

    public RoleStatus getStatus() {
        return status;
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
