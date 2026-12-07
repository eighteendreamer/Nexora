package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.application.command.CreateEmployeeCommand;
import com.nexora.organization.application.command.DisableEmployeeCommand;
import com.nexora.organization.application.command.OnboardEmployeeCommand;
import com.nexora.organization.application.command.ResignEmployeeCommand;
import com.nexora.organization.application.command.UpdateEmployeeCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeName;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.model.Phone;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.PositionRepository;
import com.nexora.organization.domain.service.EmployeeNoUniquenessPolicy;
import com.nexora.organization.domain.service.EmployeeStatusGuard;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工档案写用例：创建、修改、入职、离职、禁用、启用。
 *
 * <p>归属关系（部门 / 团队）刻意拆到 {@link EmployeeAffiliationCommandService}：
 * 档案生命周期与归属关系是两类不同的业务动作，前者改变员工自身状态，
 * 后者改变的是关系聚合。混在一个类里会让「改档案」与「调归属」
 * 共享一堆只对其中一方有意义的依赖。
 *
 * <p>跨聚合规则委托领域服务：工号唯一性走
 * {@link EmployeeNoUniquenessPolicy}，岗位变更前的状态校验走
 * {@link EmployeeStatusGuard}。应用层不重新实现这些判断，
 * 避免同一条规则出现两套实现（AGENTS.md）。
 */
@Service
public class EmployeeCommandService {

    private final OrganizationCommandService organizationCommandService;
    private final EmployeeRepository employeeRepository;
    private final PositionRepository positionRepository;
    private final EmployeeNoUniquenessPolicy employeeNoUniquenessPolicy;
    private final EmployeeStatusGuard employeeStatusGuard;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public EmployeeCommandService(
            OrganizationCommandService organizationCommandService,
            EmployeeRepository employeeRepository,
            PositionRepository positionRepository,
            EmployeeNoUniquenessPolicy employeeNoUniquenessPolicy,
            EmployeeStatusGuard employeeStatusGuard,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.organizationCommandService = organizationCommandService;
        this.employeeRepository = employeeRepository;
        this.positionRepository = positionRepository;
        this.employeeNoUniquenessPolicy = employeeNoUniquenessPolicy;
        this.employeeStatusGuard = employeeStatusGuard;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建员工档案，初始状态为 {@code PENDING}（待入职）。
     *
     * <p>工号唯一性是租户维度的，且<strong>离职员工的工号不可复用</strong>
     * （设计决策 D12）——复用会让「离职-复职-再离职」的历史互相覆盖，
     * 无法追溯。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        创建命令
     * @param operatorId     操作人
     * @return 新建的员工
     */
    @Transactional
    public Employee createEmployee(
            long tenantId,
            long organizationId,
            CreateEmployeeCommand command,
            String operatorId) {
        organizationCommandService.requireActiveOrganization(tenantId, organizationId);

        EmployeeNo employeeNo = EmployeeNo.of(command.employeeNo());
        employeeNoUniquenessPolicy.assertAvailable(tenantId, employeeNo);
        Long positionId = requirePositionIfPresent(
                tenantId, organizationId, command.positionId());
        if (command.managerEmployeeId() != null) {
            requireEmployee(tenantId, organizationId, command.managerEmployeeId());
        }

        Employee employee = Employee.create(
                tenantId,
                organizationId,
                employeeNo,
                EmployeeName.of(command.name()),
                Email.ofNullable(command.email()),
                Phone.ofNullable(command.phone()),
                positionId,
                command.employmentType(),
                command.workLocation(),
                command.managerEmployeeId(),
                operatorId);
        employee = employeeRepository.save(employee);
        CommandSupport.publish(eventPublisher, employee.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.create",
                String.valueOf(employee.getId()),
                false,
                "创建员工 " + employee.getEmployeeNo().value());
        return employee;
    }

    /**
     * 修改员工档案。
     *
     * <p>PATCH 语义：为 {@code null} 的字段视为「未提供」而保持原值。
     * 工号不可修改——它是租户内的人事主键，可改会让历史考勤与薪酬记录失联。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param command        修改命令
     * @param operatorId     操作人
     * @return 修改后的员工
     */
    @Transactional
    public Employee updateEmployee(
            long tenantId,
            long organizationId,
            long employeeId,
            UpdateEmployeeCommand command,
            String operatorId) {
        Employee employee = requireEmployee(tenantId, organizationId, employeeId);

        boolean profileProvided = (command.name() != null && !command.name().isBlank())
                || command.email() != null
                || command.phone() != null;
        if (profileProvided) {
            employee.updateProfile(
                    command.name() == null || command.name().isBlank()
                            ? employee.getName()
                            : EmployeeName.of(command.name()),
                    command.email() == null
                            ? employee.getEmail()
                            : Email.ofNullable(command.email()),
                    command.phone() == null
                            ? employee.getPhone()
                            : Phone.ofNullable(command.phone()),
                    operatorId);
        }
        if (command.positionId() != null
                && !Objects.equals(command.positionId(), employee.getPositionId())) {
            employeeStatusGuard.assertCanChangePosition(employee);
            employee.changePosition(
                    requirePositionIfPresent(tenantId, organizationId, command.positionId()),
                    operatorId);
        }
        boolean clearManager = Boolean.TRUE.equals(command.clearManager());
        if (!clearManager && command.managerEmployeeId() != null) {
            requireEmployee(tenantId, organizationId, command.managerEmployeeId());
        }
        employee.updateWorkInfo(
                command.employmentType(),
                command.workLocation(),
                command.managerEmployeeId(),
                clearManager,
                operatorId);

        boolean clearUser = Boolean.TRUE.equals(command.clearUser());
        String newUserId = command.userId() == null ? null : command.userId().trim();
        boolean userChanged = false;
        if (clearUser && employee.getUserId() != null) {
            employee.unbindUser(operatorId);
            userChanged = true;
        } else if (!clearUser && newUserId != null && !newUserId.isEmpty()
                && !newUserId.equals(employee.getUserId())) {
            employeeRepository.findByUserId(tenantId, newUserId).ifPresent(other -> {
                if (!other.getId().equals(employeeId)) {
                    throw new NexoraException(
                            OrganizationErrorCode.EMPLOYEE_ALREADY_BOUND,
                            "登录账号 " + newUserId + " 已绑定员工 " + other.getEmployeeNo().value());
                }
            });
            if (employee.getUserId() != null) {
                employee.unbindUser(operatorId);
            }
            employee.bindUser(newUserId, operatorId);
            userChanged = true;
        }

        employee = employeeRepository.save(employee);
        CommandSupport.publish(eventPublisher, employee.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.update",
                String.valueOf(employeeId),
                false,
                // ⚠️ 只记「改了哪几部分」，不记字段值 —— 邮箱/电话是 PII，审计表不是档案表
                "修改员工档案 " + employee.getEmployeeNo().value()
                        + "（档案=" + profileProvided
                        + "，岗位=" + (command.positionId() != null)
                        + "，账号绑定=" + userChanged + "）");
        return employee;
    }

    /**
     * 办理入职。仅允许 {@code PENDING -> ACTIVE}。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param command        入职命令
     * @param operatorId     操作人
     * @return 入职后的员工
     */
    @Transactional
    public Employee onboardEmployee(
            long tenantId,
            long organizationId,
            long employeeId,
            OnboardEmployeeCommand command,
            String operatorId) {
        Employee employee = requireEmployee(tenantId, organizationId, employeeId);
        employee.onboard(command.hiredAt(), operatorId);
        employee = employeeRepository.save(employee);
        CommandSupport.publish(eventPublisher, employee.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.onboard",
                String.valueOf(employeeId),
                false,
                "办理入职 " + employee.getEmployeeNo().value());
        return employee;
    }

    /**
     * 办理离职（高危，需二次确认）。
     *
     * <p>离职是终态：不删除任何归属关系记录，只改状态与离职日期，
     * 使历史归属可追溯（{@code 01-module-design.md} §8.2）。
     * 离职日期与原因均必填（设计决策 D26）——不记录原因与时间会让后续的
     * 离职率统计与合规追溯无从下手。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param command        离职命令
     * @param operatorId     操作人
     * @return 离职后的员工
     */
    @Transactional
    public Employee resignEmployee(
            long tenantId,
            long organizationId,
            long employeeId,
            ResignEmployeeCommand command,
            String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "办理离职");
        if (command.resignedAt() == null) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_RESIGN_DATE_INVALID, "离职日期不能为空");
        }
        Employee employee = requireEmployee(tenantId, organizationId, employeeId);
        employee.resign(command.resignedAt(), command.reason(), operatorId);
        employee = employeeRepository.save(employee);
        CommandSupport.publish(eventPublisher, employee.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.resign",
                String.valueOf(employeeId),
                // ⚠️ 高危：办理离职是终态且需二次确认（与「高危 = 调用了 requireConfirmed」同一判据）
                true,
                command.reason());
        return employee;
    }

    /**
     * 禁用员工。仅允许 {@code ACTIVE -> DISABLED}。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param command        禁用命令
     * @param operatorId     操作人
     * @return 禁用后的员工
     */
    @Transactional
    public Employee disableEmployee(
            long tenantId,
            long organizationId,
            long employeeId,
            DisableEmployeeCommand command,
            String operatorId) {
        Employee employee = requireEmployee(tenantId, organizationId, employeeId);
        employee.disable(command.reason(), operatorId);
        employee = employeeRepository.save(employee);
        CommandSupport.publish(eventPublisher, employee.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.disable",
                String.valueOf(employeeId),
                false,
                command.reason());
        return employee;
    }

    /**
     * 启用员工。仅允许 {@code DISABLED -> ACTIVE}。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param operatorId     操作人
     * @return 启用后的员工
     */
    @Transactional
    public Employee enableEmployee(
            long tenantId, long organizationId, long employeeId, String operatorId) {
        Employee employee = requireEmployee(tenantId, organizationId, employeeId);
        employee.enable(operatorId);
        employee = employeeRepository.save(employee);
        CommandSupport.publish(eventPublisher, employee.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.enable",
                String.valueOf(employeeId),
                false,
                "启用员工 " + employee.getEmployeeNo().value());
        return employee;
    }

    // ------------------------------------------------------------ 内部

    /**
     * 断言员工存在。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 员工聚合
     */
    Employee requireEmployee(long tenantId, long organizationId, long employeeId) {
        return employeeRepository
                .findById(tenantId, organizationId, employeeId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_NOT_FOUND,
                        "员工不存在，id=" + employeeId));
    }

    private Long requirePositionIfPresent(
            long tenantId, long organizationId, Long positionId) {
        if (positionId == null) {
            return null;
        }
        return positionRepository
                .findById(tenantId, organizationId, positionId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.POSITION_NOT_FOUND,
                        "岗位不存在，id=" + positionId))
                .getId();
    }
}
