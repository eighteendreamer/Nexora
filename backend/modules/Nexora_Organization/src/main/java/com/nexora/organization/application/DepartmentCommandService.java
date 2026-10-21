package com.nexora.organization.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.organization.application.command.CreateDepartmentCommand;
import com.nexora.organization.application.command.DisableDepartmentCommand;
import com.nexora.organization.application.command.MoveDepartmentCommand;
import com.nexora.organization.application.command.UpdateDepartmentCommand;
import com.nexora.organization.domain.OrganizationErrorCode;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentCode;
import com.nexora.organization.domain.model.DepartmentName;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeStatus;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.service.DepartmentTreeService;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门写用例。
 *
 * <p>本模块唯一「低频但需保证一致性」的写路径集中在这里：移动部门会牵动
 * 整棵子树的物化路径，必须在同一事务内完成（{@code 01-module-design.md} §7）。
 * 成环校验由 {@link DepartmentTreeService} 内部强制执行，调用方无法绕过。
 *
 * <p>拆分依据见 {@link OrganizationCommandService} 的 Javadoc
 * （实施文档 §51 的 Service 行数门禁）。
 */
@Service
public class DepartmentCommandService {

    private final OrganizationCommandService organizationCommandService;
    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeDepartmentRepository employeeDepartmentRepository;
    private final DepartmentTreeService departmentTreeService;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public DepartmentCommandService(
            OrganizationCommandService organizationCommandService,
            DepartmentRepository departmentRepository,
            EmployeeRepository employeeRepository,
            EmployeeDepartmentRepository employeeDepartmentRepository,
            DepartmentTreeService departmentTreeService,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.organizationCommandService = organizationCommandService;
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
        this.employeeDepartmentRepository = employeeDepartmentRepository;
        this.departmentTreeService = departmentTreeService;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建部门。
     *
     * <p><strong>两阶段落库</strong>：物化路径包含自身主键，而主键由数据库生成，
     * 因此先以占位路径 {@code /0/} 插入，回填主键后再补全真实路径
     * （{@code 03-database-design.md} §2.2）。两次 {@code save} 在同一事务内，
     * 外部读不到中间态。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param command        创建命令
     * @param operatorId     操作人
     * @return 新建的部门
     */
    @Transactional
    public Department createDepartment(
            long tenantId,
            long organizationId,
            CreateDepartmentCommand command,
            String operatorId) {
        organizationCommandService.requireActiveOrganization(tenantId, organizationId);

        DepartmentCode code = DepartmentCode.of(command.code());
        if (departmentRepository.existsByCode(tenantId, organizationId, code)) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_CODE_DUPLICATED,
                    "部门编码 " + code.value() + " 在该企业内已存在");
        }

        Department parent = command.parentId() == null
                ? null
                : requireDepartment(tenantId, organizationId, command.parentId());
        if (parent != null) {
            parent.assertActive("新增下级部门");
        }

        Department department = Department.create(
                tenantId,
                organizationId,
                command.parentId(),
                departmentTreeService.levelFor(parent),
                code,
                DepartmentName.of(command.name()),
                command.leaderEmployeeId(),
                command.sortOrder() == null ? 0 : command.sortOrder(),
                operatorId);
        departmentRepository.save(department);

        department.finalizePath(departmentTreeService.pathFor(parent, department.getId()));
        departmentRepository.save(department);

        CommandSupport.publish(eventPublisher, department.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.department.create",
                String.valueOf(department.getId()),
                false,
                "创建部门 " + code.value());
        return department;
    }

    /**
     * 修改部门名称、负责人与排序。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param command        修改命令
     * @param operatorId     操作人
     * @return 修改后的部门
     */
    @Transactional
    public Department updateDepartment(
            long tenantId,
            long organizationId,
            long departmentId,
            UpdateDepartmentCommand command,
            String operatorId) {
        Department department = requireDepartment(tenantId, organizationId, departmentId);

        if (command.name() != null && !command.name().isBlank()) {
            department.rename(DepartmentName.of(command.name()), operatorId);
        }
        if (command.leaderEmployeeId() != null) {
            department.changeLeader(
                    requireLeader(tenantId, organizationId, command.leaderEmployeeId()),
                    operatorId);
        }
        if (command.sortOrder() != null) {
            department.changeSortOrder(command.sortOrder(), operatorId);
        }

        departmentRepository.save(department);
        CommandSupport.publish(eventPublisher, department.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.department.update",
                String.valueOf(departmentId),
                false,
                "修改部门 " + department.getCode().value());
        return department;
    }

    /**
     * 移动部门（高危，需二次确认）。
     *
     * <p>整棵子树的 {@code path} 与 {@code level} 在一个事务内重建。
     * 移动子树成员时刻意不发事件：{@code DepartmentMovedEvent} 由被移动的
     * 部门发出一次即可，子树的位移是同一业务动作的派生结果。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param command        移动命令
     * @param operatorId     操作人
     * @return 移动后的部门
     */
    @Transactional
    public Department moveDepartment(
            long tenantId,
            long organizationId,
            long departmentId,
            MoveDepartmentCommand command,
            String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "移动部门");
        Department department = requireDepartment(tenantId, organizationId, departmentId);

        Department newParent = null;
        if (command.newParentId() != null) {
            newParent = requireDepartment(tenantId, organizationId, command.newParentId());
            newParent.assertActive("接纳下级部门");
        }

        departmentTreeService.moveTo(department, newParent, operatorId);
        CommandSupport.publish(eventPublisher, department.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.department.move",
                String.valueOf(departmentId),
                true,
                command.reason());
        return department;
    }

    /**
     * 停用部门（高危，需二次确认）。
     *
     * <p>刻意<strong>不级联</strong>（设计决策 D25）：存在下级或仍有在职员工时拒绝，
     * 如何处置由使用者决定。级联停用会一次性冻结一整棵子树，
     * 而使用者往往只想停用其中一个节点。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @param command        停用命令
     * @param operatorId     操作人
     * @return 停用后的部门
     */
    @Transactional
    public Department disableDepartment(
            long tenantId,
            long organizationId,
            long departmentId,
            DisableDepartmentCommand command,
            String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "停用部门");
        Department department = requireDepartment(tenantId, organizationId, departmentId);

        if (!departmentRepository.findChildren(tenantId, organizationId, departmentId).isEmpty()) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_HAS_CHILDREN,
                    "部门 " + department.getCode().value() + " 存在下级部门，请先处理下级");
        }
        if (countActiveEmployees(tenantId, organizationId, departmentId) > 0) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_NOT_EMPTY,
                    "部门 " + department.getCode().value() + " 下仍有在职员工，请先调整归属");
        }

        department.disable(command.reason(), operatorId);
        departmentRepository.save(department);
        CommandSupport.publish(eventPublisher, department.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "organization",
                "organization.department.disable",
                String.valueOf(departmentId),
                true,
                command.reason());
        return department;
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

    /**
     * 校验部门负责人候选。
     *
     * <p>契约只要求「负责人必须是本企业的员工」（{@code DEPARTMENT_LEADER_INVALID}），
     * 不要求必须已归属该部门——实践中常有上级部门负责人兼管下级部门。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param employeeId     员工标识
     * @return 员工标识
     */
    private Long requireLeader(long tenantId, long organizationId, long employeeId) {
        Employee employee = employeeRepository
                .findById(tenantId, organizationId, employeeId)
                .orElseThrow(() -> new NexoraException(
                        OrganizationErrorCode.DEPARTMENT_LEADER_INVALID,
                        "员工 " + employeeId + " 不属于该企业，不能担任部门负责人"));
        if (employee.getStatus() == EmployeeStatus.RESIGNED) {
            throw new NexoraException(
                    OrganizationErrorCode.DEPARTMENT_LEADER_INVALID,
                    "员工 " + employee.getEmployeeNo().value() + " 已离职，不能担任部门负责人");
        }
        return employeeId;
    }

    /**
     * 统计部门下的在职员工数。
     *
     * <p>关系记录按设计保留离职员工的历史归属（设计决策 D7），
     * 因此不能直接数关系条数，必须回到员工状态判定。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param departmentId   部门标识
     * @return 在职员工数
     */
    private long countActiveEmployees(long tenantId, long organizationId, long departmentId) {
        List<Long> employeeIds = employeeDepartmentRepository.findEmployeeIdsByDepartment(
                tenantId, organizationId, departmentId);
        if (employeeIds.isEmpty()) {
            return 0L;
        }
        return employeeRepository.findByIds(tenantId, organizationId, employeeIds).stream()
                .filter(employee -> employee.getStatus() == EmployeeStatus.ACTIVE)
                .count();
    }
}
