package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.application.command.AddEmployeeDepartmentCommand;
import com.nexora.organization.application.command.AddEmployeeTeamCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.model.EmployeeTeam;
import com.nexora.organization.domain.model.Team;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeTeamRepository;
import com.nexora.organization.domain.repository.TeamRepository;
import com.nexora.organization.domain.service.EmployeeStatusGuard;
import com.nexora.organization.domain.service.PrimaryDepartmentPolicy;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工归属关系写用例：员工-部门、员工-团队。
 *
 * <p>关系是<strong>独立聚合</strong>，它们无法自行得知员工状态，
 * 因此「离职 / 非在职员工不得新增归属」这条跨聚合规则由
 * {@link EmployeeStatusGuard} 承担。本类只做编排。
 *
 * <p>主部门唯一性是<strong>跨记录</strong>约束：设置主部门时先由
 * {@link PrimaryDepartmentPolicy} 清除该员工其它记录的主部门标记，
 * 数据库的部分唯一索引 {@code uk_emp_dept_primary} 是并发场景的最终兜底
 * （设计决策 D20）。两者都在，因为它们解决的不是同一个问题——
 * 前者给出可读错误，后者保证正确性。
 */
@Service
public class EmployeeAffiliationCommandService {

    private final EmployeeCommandService employeeCommandService;
    private final EmployeeDepartmentRepository employeeDepartmentRepository;
    private final EmployeeTeamRepository employeeTeamRepository;
    private final DepartmentRepository departmentRepository;
    private final TeamRepository teamRepository;
    private final PrimaryDepartmentPolicy primaryDepartmentPolicy;
    private final EmployeeStatusGuard employeeStatusGuard;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public EmployeeAffiliationCommandService(
            EmployeeCommandService employeeCommandService,
            EmployeeDepartmentRepository employeeDepartmentRepository,
            EmployeeTeamRepository employeeTeamRepository,
            DepartmentRepository departmentRepository,
            TeamRepository teamRepository,
            PrimaryDepartmentPolicy primaryDepartmentPolicy,
            EmployeeStatusGuard employeeStatusGuard,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.employeeCommandService = employeeCommandService;
        this.employeeDepartmentRepository = employeeDepartmentRepository;
        this.employeeTeamRepository = employeeTeamRepository;
        this.departmentRepository = departmentRepository;
        this.teamRepository = teamRepository;
        this.primaryDepartmentPolicy = primaryDepartmentPolicy;
        this.employeeStatusGuard = employeeStatusGuard;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    // ------------------------------------------------------------ 部门归属

    /**
     * 新增员工-部门归属。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param command        新增命令
     * @param operatorId     操作人
     * @return 新建的关系
     */
    @Transactional
    public EmployeeDepartment addEmployeeDepartment(
            long tenantId,
            long organizationId,
            long employeeId,
            AddEmployeeDepartmentCommand command,
            String operatorId) {
        Employee employee = employeeCommandService.requireEmployee(
                tenantId, organizationId, employeeId);
        employeeStatusGuard.assertCanChangeAffiliation(employee);

        Department department = requireDepartment(
                tenantId, organizationId, command.departmentId());
        department.assertActive("新增员工归属");

        if (employeeDepartmentRepository
                .findByEmployeeAndDepartment(
                        tenantId, organizationId, employeeId, command.departmentId())
                .isPresent()) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_DEPARTMENT_DUPLICATED,
                    "员工 " + employee.getEmployeeNo().value()
                            + " 已归属部门 " + command.departmentId());
        }
        if (command.isPrimary()) {
            primaryDepartmentPolicy.clearOtherPrimary(
                    tenantId, organizationId, employeeId, command.departmentId(), operatorId);
        }

        EmployeeDepartment relation = EmployeeDepartment.create(
                tenantId,
                organizationId,
                employeeId,
                command.departmentId(),
                command.isPrimary(),
                command.joinedAt(),
                operatorId);
        relation = employeeDepartmentRepository.save(relation);
        CommandSupport.publish(eventPublisher, relation.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.department.add",
                String.valueOf(employeeId),
                false,
                "员工 " + employee.getEmployeeNo().value()
                        + " 加入部门 " + department.getCode().value());
        return relation;
    }

    /**
     * 把指定部门设为员工的主部门。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @param operatorId     操作人
     * @return 设为主部门的归属关系
     */
    @Transactional
    public EmployeeDepartment setPrimaryDepartment(
            long tenantId,
            long organizationId,
            long employeeId,
            long departmentId,
            String operatorId) {
        Employee employee = employeeCommandService.requireEmployee(
                tenantId, organizationId, employeeId);
        employeeStatusGuard.assertCanChangeAffiliation(employee);

        EmployeeDepartment relation = employeeDepartmentRepository
                .findByEmployeeAndDepartment(tenantId, organizationId, employeeId, departmentId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_DEPARTMENT_NOT_FOUND,
                        "员工 " + employeeId + " 未归属部门 " + departmentId));

        primaryDepartmentPolicy.clearOtherPrimary(
                tenantId, organizationId, employeeId, departmentId, operatorId);
        relation.markPrimary(operatorId);
        relation = employeeDepartmentRepository.save(relation);
        CommandSupport.publish(eventPublisher, relation.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.department.set-primary",
                String.valueOf(employeeId),
                false,
                // ⚠️ 主部门决定数据范围（department 维度可见性），改它比普通归属变更更重要
                "员工 " + employee.getEmployeeNo().value()
                        + " 的主部门改为 " + departmentId);
        return relation;
    }

    /**
     * 移除员工-部门归属。
     *
     * <p>只删关系记录，不动员工档案：归属是关系，员工是主体。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param departmentId   部门标识
     * @param operatorId     操作人
     */
    @Transactional
    public void removeEmployeeDepartment(
            long tenantId,
            long organizationId,
            long employeeId,
            long departmentId,
            String operatorId) {
        Employee employee = employeeCommandService.requireEmployee(
                tenantId, organizationId, employeeId);
        employeeStatusGuard.assertCanChangeAffiliation(employee);

        EmployeeDepartment relation = employeeDepartmentRepository
                .findByEmployeeAndDepartment(tenantId, organizationId, employeeId, departmentId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_DEPARTMENT_NOT_FOUND,
                        "员工 " + employeeId + " 未归属部门 " + departmentId));

        employeeDepartmentRepository.delete(tenantId, organizationId, employeeId, departmentId);
        CommandSupport.publish(eventPublisher, List.of(relation.removedEvent()));
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.department.remove",
                String.valueOf(employeeId),
                false,
                "员工 " + employee.getEmployeeNo().value() + " 移出部门 " + departmentId);
    }

    // ------------------------------------------------------------ 团队归属

    /**
     * 新增员工-团队归属。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param command        新增命令
     * @param operatorId     操作人
     * @return 新建的关系
     */
    @Transactional
    public EmployeeTeam addEmployeeTeam(
            long tenantId,
            long organizationId,
            long employeeId,
            AddEmployeeTeamCommand command,
            String operatorId) {
        Employee employee = employeeCommandService.requireEmployee(
                tenantId, organizationId, employeeId);
        employeeStatusGuard.assertCanChangeAffiliation(employee);

        Team team = requireTeam(tenantId, organizationId, command.teamId());
        team.assertActive("新增员工归属");

        if (employeeTeamRepository
                .findByEmployeeAndTeam(tenantId, organizationId, employeeId, command.teamId())
                .isPresent()) {
            throw new NexoraException(
                    OrganizationErrorCode.EMPLOYEE_TEAM_DUPLICATED,
                    "员工 " + employee.getEmployeeNo().value()
                            + " 已属于团队 " + command.teamId());
        }

        EmployeeTeam relation = EmployeeTeam.create(
                tenantId,
                organizationId,
                employeeId,
                command.teamId(),
                command.teamRole(),
                command.joinedAt(),
                operatorId);
        relation = employeeTeamRepository.save(relation);
        CommandSupport.publish(eventPublisher, relation.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.team.add",
                String.valueOf(employeeId),
                false,
                "员工 " + employee.getEmployeeNo().value()
                        + " 加入团队 " + team.getCode().value());
        return relation;
    }

    /**
     * 移除员工-团队归属。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @param teamId         团队标识
     * @param operatorId     操作人
     */
    @Transactional
    public void removeEmployeeTeam(
            long tenantId,
            long organizationId,
            long employeeId,
            long teamId,
            String operatorId) {
        Employee employee = employeeCommandService.requireEmployee(
                tenantId, organizationId, employeeId);
        employeeStatusGuard.assertCanChangeAffiliation(employee);

        EmployeeTeam relation = employeeTeamRepository
                .findByEmployeeAndTeam(tenantId, organizationId, employeeId, teamId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.EMPLOYEE_TEAM_NOT_FOUND,
                        "员工 " + employeeId + " 不属于团队 " + teamId));

        employeeTeamRepository.delete(tenantId, organizationId, employeeId, teamId);
        CommandSupport.publish(eventPublisher, List.of(relation.removedEvent()));
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.employee.team.remove",
                String.valueOf(employeeId),
                false,
                "员工 " + employee.getEmployeeNo().value() + " 移出团队 " + teamId);
    }

    // ------------------------------------------------------------ 内部

    private Department requireDepartment(
            long tenantId, long organizationId, long departmentId) {
        return departmentRepository
                .findById(tenantId, organizationId, departmentId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.DEPARTMENT_NOT_FOUND,
                        "部门不存在，id=" + departmentId));
    }

    private Team requireTeam(long tenantId, long organizationId, long teamId) {
        return teamRepository
                .findById(tenantId, organizationId, teamId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.TEAM_NOT_FOUND, "团队不存在，id=" + teamId));
    }
}
