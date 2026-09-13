package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.EmployeeDepartmentChangedEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 员工-部门关系聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §7。关系单独成聚合而非塞进 {@link Employee}：
 * 一名员工可能挂多个部门，若放进员工聚合，每次调整一个部门归属都要加载并锁住
 * 整名员工，在批量调岗场景下会产生大量无谓冲突。
 *
 * <p>不变式 1「{@code (tenantId, employeeId, departmentId)} 唯一」由数据库唯一约束
 * 兜底；不变式 2「一名员工最多一个主部门」由领域服务 {@code PrimaryDepartmentPolicy}
 * 与数据库<strong>部分唯一索引</strong>双重保证——并发设置主部门时业务层校验会失效，
 * 数据库约束不会（设计决策 D20）。
 */
public class EmployeeDepartment {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private final Long employeeId;
    private final Long departmentId;
    private boolean primary;
    private LocalDate joinedAt;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private EmployeeDepartment(
            Long id,
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Long departmentId,
            boolean primary,
            LocalDate joinedAt,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.employeeId = Objects.requireNonNull(employeeId, "员工标识不能为空");
        this.departmentId = Objects.requireNonNull(departmentId, "部门标识不能为空");
        this.primary = primary;
        this.joinedAt = joinedAt;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 建立员工与部门的归属关系。
     *
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @param primary        是否同时设为主部门
     * @param joinedAt       加入该部门的日期，可为 {@code null}
     * @param operatorId     操作人
     * @return 新建的关系聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static EmployeeDepartment create(
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Long departmentId,
            boolean primary,
            LocalDate joinedAt,
            String operatorId) {
        Instant now = Instant.now();
        EmployeeDepartment relation = new EmployeeDepartment(
                null,
                tenantId,
                organizationId,
                employeeId,
                departmentId,
                primary,
                joinedAt,
                now,
                operatorId,
                now,
                operatorId);
        relation.domainEvents.add(EmployeeDepartmentChangedEvent.of(
                tenantId, organizationId, employeeId, departmentId, RelationChangeAction.ADD));
        return relation;
    }

    /**
     * 从持久化数据恢复聚合。恢复过程不产生领域事件。
     *
     * @param id             主键
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @param primary        是否为主部门
     * @param joinedAt       加入日期，可为 {@code null}
     * @param createdAt      创建时间
     * @param createdBy      创建人
     * @param updatedAt      更新时间
     * @param updatedBy      更新人
     * @return 恢复后的关系聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static EmployeeDepartment rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            Long employeeId,
            Long departmentId,
            boolean primary,
            LocalDate joinedAt,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new EmployeeDepartment(
                id,
                tenantId,
                organizationId,
                employeeId,
                departmentId,
                primary,
                joinedAt,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 设为主部门。
     *
     * <p>调用方（{@code PrimaryDepartmentPolicy}）必须已清除该员工的其它主部门标记。
     *
     * @param operatorId 操作人
     */
    public void markPrimary(String operatorId) {
        if (this.primary) {
            return;
        }
        this.primary = true;
        touch(operatorId);
        domainEvents.add(EmployeeDepartmentChangedEvent.of(
                tenantId,
                organizationId,
                employeeId,
                departmentId,
                RelationChangeAction.SET_PRIMARY));
    }

    /**
     * 清除主部门标记。由 {@code PrimaryDepartmentPolicy} 在设置新主部门时调用。
     *
     * <p>刻意不产生事件：真正有业务含义的变更是「哪个部门成为主部门」，
     * 由新主部门发出的 {@code SET_PRIMARY} 表达；旧标记的清除是维持不变式的派生动作，
     * 额外发事件只会让订阅方收到噪声。
     *
     * @param operatorId 操作人
     */
    public void clearPrimary(String operatorId) {
        if (!this.primary) {
            return;
        }
        this.primary = false;
        touch(operatorId);
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 是否为主部门。
     *
     * @return 主部门返回 {@code true}
     */
    public boolean isPrimary() {
        return primary;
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
     * 回填主键。持久化后由仓储调用。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
    }

    /**
     * 构造「已移除」事件。关系被删除后聚合本身已不存在，
     * 因此由应用服务在删除成功后直接发布该事件。
     *
     * @return 员工部门归属移除事件
     */
    public EmployeeDepartmentChangedEvent removedEvent() {
        return EmployeeDepartmentChangedEvent.of(
                tenantId, organizationId, employeeId, departmentId, RelationChangeAction.REMOVE);
    }

    // ---------------------------------------------------------------- 内部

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

    public Long getDepartmentId() {
        return departmentId;
    }

    public LocalDate getJoinedAt() {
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

    /** @return 已收集但未发布的领域事件（只读视图，测试用）。 */
    public List<Object> peekDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }
}
