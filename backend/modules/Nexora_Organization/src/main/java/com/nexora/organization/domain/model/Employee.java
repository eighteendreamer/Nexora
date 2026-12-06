package com.nexora.organization.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.event.EmployeeCreatedEvent;
import com.nexora.organization.domain.event.EmployeeDisabledEvent;
import com.nexora.organization.domain.event.EmployeeOnboardedEvent;
import com.nexora.organization.domain.event.EmployeePositionChangedEvent;
import com.nexora.organization.domain.event.EmployeeProfileUpdatedEvent;
import com.nexora.organization.domain.event.EmployeeResignedEvent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 员工聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §6。员工档案与用户账号是<strong>两件事</strong>：
 * 档案天然属于某个租户，账号是租户级身份；先有档案后有账号是常态，
 * 因此 {@code userId} 弱关联且可为空，且不建到 IAM 用户表的外键
 * （实施文档 §4.2 禁止跨模块 Entity 引用）。
 *
 * <p>状态机见 {@link EmployeeStatus}，其中 {@code RESIGNED} 是终态。
 */
public class Employee {

    /** 已收集但尚未发布的领域事件。 */
    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final Long organizationId;
    private String userId;
    private final EmployeeNo employeeNo;
    private EmployeeName name;
    private Email email;
    private Phone phone;
    private Long positionId;
    private EmployeeStatus status;
    private LocalDate hiredAt;
    private LocalDate resignedAt;
    private long version;
    private final Instant createdAt;
    private final String createdBy;
    /** 允许的雇佣类型。 */
    public static final java.util.Set<String> ALLOWED_EMPLOYMENT_TYPES =
            java.util.Set.of("FULL_TIME", "PART_TIME", "INTERN", "CONTRACTOR", "OUTSOURCED");

    private Instant updatedAt;
    private String updatedBy;
    private String employmentType;
    private String workLocation;
    private Long managerEmployeeId;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private Employee(
            Long id,
            Long tenantId,
            Long organizationId,
            String userId,
            EmployeeNo employeeNo,
            EmployeeName name,
            Email email,
            Phone phone,
            Long positionId,
            EmployeeStatus status,
            LocalDate hiredAt,
            LocalDate resignedAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            String employmentType,
            String workLocation,
            Long managerEmployeeId) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.organizationId = Objects.requireNonNull(organizationId, "企业标识不能为空");
        this.userId = userId;
        this.employeeNo = Objects.requireNonNull(employeeNo, "工号不能为空");
        this.name = Objects.requireNonNull(name, "员工姓名不能为空");
        this.email = email;
        this.phone = phone;
        this.positionId = positionId;
        this.status = Objects.requireNonNull(status, "员工状态不能为空");
        this.hiredAt = hiredAt;
        this.resignedAt = resignedAt;
        this.version = version;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
        this.employmentType = normalizeEmploymentType(employmentType);
        this.workLocation = normalizeWorkLocation(workLocation);
        this.managerEmployeeId = validateManager(id, managerEmployeeId);
        assertResignedAtMatchesStatus();
    }

    /**
     * 离职日期与状态必须<strong>双向</strong>一致。
     *
     * <p>库层 {@code ck_employee_resigned_at} 写的是
     * {@code (status = 'RESIGNED') = (resigned_at IS NOT NULL)}——是<strong>等价</strong>
     * 而不是单向蕴含。两个方向都要拦：
     * <ul>
     *   <li>离职却无日期：报表里离职人数按日期分组会漏掉这些人；</li>
     *   <li>非离职却带日期：员工复职时忘了清 {@code resigned_at}，
     *       报表里出现「在职但有离职日期」的人，而这种行不会报错。</li>
     * </ul>
     *
     * <p>构造器里校验而不只在 {@link #resign} 里校验，是因为
     * {@code resign} 只覆盖正向；反向（复职 / 反序列化 / 将来可能的批量导入）
     * 都经过构造器。放在这里才能「新建、更新、恢复」三个入口都拦住——
     * 否则库层拒绝会表现为 <strong>500</strong> 而不是 400。
     *
     * @throws NexoraException 状态与离职日期不一致
     */
    private void assertResignedAtMatchesStatus() {
        boolean resigned = status == EmployeeStatus.RESIGNED;
        if (resigned == (resignedAt != null)) {
            return;
        }
        throw new NexoraException(
                OrganizationErrorCode.EMPLOYEE_RESIGN_DATE_INVALID,
                resigned
                        ? "员工 " + employeeNo.value() + " 已离职，必须提供离职日期"
                        : "员工 " + employeeNo.value() + " 状态为 " + status
                                + "，不得带离职日期：" + resignedAt);
    }

    /**
     * 创建员工档案。初始状态为 {@link EmployeeStatus#PENDING}（待入职）。
     *
     * <p>{@code PENDING} 的用途：邀请发出但对方尚未接受时，HR 可以提前录入信息，
     * 接受邀请后再转 {@code ACTIVE}（§6.2）。
     *
     * @param tenantId       所属租户标识
     * @param organizationId 所属企业标识
     * @param employeeNo     工号，租户内唯一且离职后不可复用
     * @param name           姓名
     * @param email          邮箱，可为 {@code null}
     * @param phone          手机号，可为 {@code null}
     * @param positionId     岗位标识，可为 {@code null}
     * @param operatorId     操作人
     * @return 新建的员工聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Employee create(
            Long tenantId,
            Long organizationId,
            EmployeeNo employeeNo,
            EmployeeName name,
            Email email,
            Phone phone,
            Long positionId,
            String operatorId) {
        return create(tenantId, organizationId, employeeNo, name, email, phone, positionId,
                null, null, null, operatorId);
    }

    /** 创建员工档案（含雇佣类型、工作地与直属上级）。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Employee create(
            Long tenantId,
            Long organizationId,
            EmployeeNo employeeNo,
            EmployeeName name,
            Email email,
            Phone phone,
            Long positionId,
            String employmentType,
            String workLocation,
            Long managerEmployeeId,
            String operatorId) {
        Instant now = Instant.now();
        Employee employee = new Employee(
                null,
                tenantId,
                organizationId,
                null,
                employeeNo,
                name,
                email,
                phone,
                positionId,
                EmployeeStatus.PENDING,
                null,
                null,
                0L,
                now,
                operatorId,
                now,
                operatorId,
                employmentType,
                workLocation,
                managerEmployeeId);
        employee.domainEvents.add(
                EmployeeCreatedEvent.of(tenantId, organizationId, 0L, employeeNo.value()));
        return employee;
    }

    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Employee rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            String userId,
            EmployeeNo employeeNo,
            EmployeeName name,
            Email email,
            Phone phone,
            Long positionId,
            EmployeeStatus status,
            LocalDate hiredAt,
            LocalDate resignedAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return rehydrate(id, tenantId, organizationId, userId, employeeNo, name, email, phone,
                positionId, status, hiredAt, resignedAt, version, createdAt, createdBy,
                updatedAt, updatedBy, null, null, null);
    }

    /** 从持久化数据恢复聚合（含雇佣类型、工作地与直属上级）。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Employee rehydrate(
            Long id,
            Long tenantId,
            Long organizationId,
            String userId,
            EmployeeNo employeeNo,
            EmployeeName name,
            Email email,
            Phone phone,
            Long positionId,
            EmployeeStatus status,
            LocalDate hiredAt,
            LocalDate resignedAt,
            long version,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy,
            String employmentType,
            String workLocation,
            Long managerEmployeeId) {
        return new Employee(
                id,
                tenantId,
                organizationId,
                userId,
                employeeNo,
                name,
                email,
                phone,
                positionId,
                status,
                hiredAt,
                resignedAt,
                version,
                createdAt,
                createdBy,
                updatedAt,
                updatedBy,
                employmentType,
                workLocation,
                managerEmployeeId);
    }

    // ---------------------------------------------------------------- 行为

    /**
     * 入职。仅允许 {@code PENDING -> ACTIVE}。
     *
     * @param hiredAt    入职日期，为 {@code null} 时取当天
     * @param operatorId 操作人
     */
    public void onboard(LocalDate hiredAt, String operatorId) {
        assertNotResigned("入职");
        if (status != EmployeeStatus.PENDING) {
            throw illegalTransition("入职", EmployeeStatus.PENDING);
        }
        LocalDate date = hiredAt == null ? LocalDate.now() : hiredAt;
        this.hiredAt = date;
        this.status = EmployeeStatus.ACTIVE;
        touch(operatorId);
        domainEvents.add(EmployeeOnboardedEvent.of(
                tenantId, organizationId, requireId(), date));
    }

    /**
     * 离职。允许 {@code ACTIVE -> RESIGNED} 与 {@code DISABLED -> RESIGNED}，
     * {@code RESIGNED} 为终态，拒绝一切后续变更。
     *
     * <p>离职不删除任何关系记录，只改状态——历史归属关系必须可追溯
     * （{@code 01-module-design.md} §8.2）。
     *
     * @param resignedAt 离职日期
     * @param reason     离职原因
     * @param operatorId 操作人
     * @throws NexoraException 已是离职终态、状态不允许离职、或离职日期早于入职日期
     */
    public void resign(LocalDate resignedAt, String reason, String operatorId) {
        assertNotResigned("办理离职");
        if (status != EmployeeStatus.ACTIVE && status != EmployeeStatus.DISABLED) {
            throw illegalTransition("办理离职", EmployeeStatus.ACTIVE);
        }
        LocalDate date = Objects.requireNonNull(resignedAt, "离职日期不能为空");
        if (hiredAt != null && date.isBefore(hiredAt)) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_RESIGN_DATE_INVALID,
                    "员工 " + employeeNo.value() + " 的离职日期 " + date
                            + " 早于入职日期 " + hiredAt);
        }
        this.resignedAt = date;
        this.status = EmployeeStatus.RESIGNED;
        touch(operatorId);
        domainEvents.add(EmployeeResignedEvent.of(
                tenantId,
                organizationId,
                requireId(),
                date,
                reason == null ? "" : reason.trim()));
    }

    /**
     * 禁用。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * @param reason     禁用原因
     * @param operatorId 操作人
     */
    public void disable(String reason, String operatorId) {
        assertNotResigned("禁用");
        if (status != EmployeeStatus.ACTIVE) {
            throw illegalTransition("禁用", EmployeeStatus.ACTIVE);
        }
        this.status = EmployeeStatus.DISABLED;
        touch(operatorId);
        domainEvents.add(EmployeeDisabledEvent.of(
                tenantId, organizationId, requireId(), reason == null ? "" : reason.trim()));
    }

    /**
     * 启用。仅允许 {@code DISABLED -> ACTIVE}。事件契约未定义员工启用事件，故仅留审计。
     *
     * @param operatorId 操作人
     */
    public void enable(String operatorId) {
        assertNotResigned("启用");
        if (status != EmployeeStatus.DISABLED) {
            throw illegalTransition("启用", EmployeeStatus.DISABLED);
        }
        this.status = EmployeeStatus.ACTIVE;
        touch(operatorId);
    }

    /**
     * 修改档案信息。离职后档案本身仍可修改（联系方式等留档信息），
     * 受限的是部门/团队归属与岗位（§6.4）。
     *
     * @param newName    新姓名
     * @param newEmail   新邮箱，可为 {@code null}
     * @param newPhone   新手机号，可为 {@code null}
     * @param operatorId 操作人
     */
    public void updateProfile(
            EmployeeName newName, Email newEmail, Phone newPhone, String operatorId) {
        Objects.requireNonNull(newName, "员工姓名不能为空");
        String oldEmail = email == null ? null : email.value();
        String newEmailValue = newEmail == null ? null : newEmail.value();
        String oldPhone = phone == null ? null : phone.value();
        String newPhoneValue = newPhone == null ? null : newPhone.value();
        if (this.name.value().equals(newName.value())
                && Objects.equals(oldEmail, newEmailValue)
                && Objects.equals(oldPhone, newPhoneValue)) {
            return;
        }
        this.name = newName;
        this.email = newEmail;
        this.phone = newPhone;
        touch(operatorId);
        domainEvents.add(EmployeeProfileUpdatedEvent.of(
                tenantId, organizationId, requireId()));
    }

    /** 更新雇佣类型、工作地与直属上级。 */
    public void updateWorkInfo(
            String newEmploymentType,
            String newWorkLocation,
            Long newManagerEmployeeId,
            boolean clearManager,
            String operatorId) {
        boolean changed = false;
        if (newEmploymentType != null) {
            String normalized = normalizeEmploymentType(newEmploymentType);
            if (!Objects.equals(this.employmentType, normalized)) {
                this.employmentType = normalized;
                changed = true;
            }
        }
        if (newWorkLocation != null) {
            String normalized = normalizeWorkLocation(newWorkLocation);
            if (!Objects.equals(this.workLocation, normalized)) {
                this.workLocation = normalized;
                changed = true;
            }
        }
        if (clearManager) {
            if (this.managerEmployeeId != null) {
                this.managerEmployeeId = null;
                changed = true;
            }
        } else if (newManagerEmployeeId != null) {
            Long validated = validateManager(this.id, newManagerEmployeeId);
            if (!Objects.equals(this.managerEmployeeId, validated)) {
                this.managerEmployeeId = validated;
                changed = true;
            }
        }
        if (changed) {
            touch(operatorId);
        }
    }

    private static String normalizeEmploymentType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (!ALLOWED_EMPLOYMENT_TYPES.contains(normalized)) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "雇佣类型非法：" + raw + "（允许值："
                            + String.join(", ", ALLOWED_EMPLOYMENT_TYPES) + "）");
        }
        return normalized;
    }

    private static String normalizeWorkLocation(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 128) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "工作地长度不能超过 128，实际：" + trimmed.length());
        }
        return trimmed;
    }

    private static Long validateManager(Long selfId, Long managerId) {
        if (managerId == null) {
            return null;
        }
        if (managerId <= 0) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "直属上级标识必须为正数：" + managerId);
        }
        if (selfId != null && selfId.equals(managerId)) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "直属上级不能是员工本人");
        }
        return managerId;
    }

    /**
     * 变更岗位。{@code null} 表示清除岗位。离职员工不可变更岗位。
     *
     * @param newPositionId 新岗位标识，可为 {@code null}
     * @param operatorId    操作人
     */
    public void changePosition(Long newPositionId, String operatorId) {
        assertNotResigned("变更岗位");
        if (Objects.equals(this.positionId, newPositionId)) {
            return;
        }
        Long oldPositionId = this.positionId;
        this.positionId = newPositionId;
        touch(operatorId);
        domainEvents.add(EmployeePositionChangedEvent.of(
                tenantId, organizationId, requireId(), oldPositionId, newPositionId));
    }

    /**
     * 绑定账号。由邀请接受流程回填 {@code user_id}。
     *
     * @param newUserId  账号标识
     * @param operatorId 操作人
     * @throws NexoraException 该员工已绑定账号，或员工已离职
     */
    public void bindUser(String newUserId, String operatorId) {
        if (newUserId == null || newUserId.isBlank()) {
            throw new IllegalArgumentException("账号标识不能为空");
        }
        if (this.userId != null) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_ALREADY_BOUND,
                    "员工 " + employeeNo.value() + " 已绑定账号 " + this.userId);
        }
        assertNotResigned("绑定账号");
        this.userId = newUserId.trim();
        touch(operatorId);
    }

    /**
     * 解除绑定账号。
     *
     * @param operatorId 操作人
     */
    public void unbindUser(String operatorId) {
        assertNotResigned("解除账号绑定");
        if (this.userId == null) {
            return;
        }
        this.userId = null;
        touch(operatorId);
    }

    // ---------------------------------------------------------------- 查询

    /**
     * 员工当前是否在职。
     *
     * @return 状态为 {@code ACTIVE} 返回 {@code true}
     */
    public boolean isActive() {
        return status == EmployeeStatus.ACTIVE;
    }

    /**
     * 断言员工未处于离职终态。供跨聚合场景（归属关系、岗位）复用同一规则。
     *
     * @param action 被拒绝的动作描述
     * @throws NexoraException 员工已离职
     */
    public void assertNotResigned(String action) {
        if (status == EmployeeStatus.RESIGNED) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_RESIGNED,
                    "员工 " + employeeNo.value() + " 已离职，无法执行：" + action);
        }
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
     * 回填主键。持久化后由仓储调用，使已收集的事件能带上真实员工标识。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
        for (int i = 0; i < domainEvents.size(); i++) {
            Object event = domainEvents.get(i);
            if (event instanceof EmployeeCreatedEvent created && created.employeeId() == 0L) {
                domainEvents.set(
                        i,
                        EmployeeCreatedEvent.of(
                                created.tenantId(),
                                created.organizationId(),
                                id,
                                created.employeeNo()));
            }
        }
    }

    // ---------------------------------------------------------------- 内部

    private NexoraException illegalTransition(String action, EmployeeStatus expected) {
        return new NexoraException(
                OrganizationErrorCode.ILLEGAL_STATUS_TRANSITION,
                "员工 " + employeeNo.value() + " 当前状态为 " + status
                        + "，执行「" + action + "」要求状态为 " + expected);
    }

    private long requireId() {
        if (id == null) {
            throw new IllegalStateException("员工尚未持久化，无法产生带标识的领域事件");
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

    public String getUserId() {
        return userId;
    }

    public EmployeeNo getEmployeeNo() {
        return employeeNo;
    }

    public EmployeeName getName() {
        return name;
    }

    public Email getEmail() {
        return email;
    }

    public Phone getPhone() {
        return phone;
    }

    public Long getPositionId() {
        return positionId;
    }

    public EmployeeStatus getStatus() {
        return status;
    }

    public LocalDate getHiredAt() {
        return hiredAt;
    }

    public LocalDate getResignedAt() {
        return resignedAt;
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

    public String getEmploymentType() {
        return employmentType;
    }

    public String getWorkLocation() {
        return workLocation;
    }

    public Long getManagerEmployeeId() {
        return managerEmployeeId;
    }

    /** @return 已收集但未发布的领域事件（只读视图，测试用）。 */
    public List<Object> peekDomainEvents() {
        return Collections.unmodifiableList(domainEvents);
    }
}
