package com.nexora.organization.application;

import com.nexora.organization.api.DepartmentSnapshot;
import com.nexora.organization.api.EmployeeSnapshot;
import com.nexora.organization.api.OrganizationQueryFacade;
import com.nexora.organization.api.OrganizationSnapshot;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.model.EmployeeStatus;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.repository.OrganizationRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 企业组织查询门面实现。
 *
 * <p>刻意不复用 {@link OrganizationQueryService}：门面的语义是「查不到就返回空」，
 * 而查询用例对「不存在」是当作错误抛出的。两者的失败语义不同，
 * 强行复用会让一方扭曲自己的语义——这正是 M01 在同名实现上做的取舍。
 *
 * <p>实现放在 {@code application} 而非 {@code api}：api 包是对外契约，
 * 架构测试禁止它依赖领域模型，因此转换逻辑必须在包外。
 */
@Service
@Transactional(readOnly = true)
public class OrganizationQueryFacadeImpl implements OrganizationQueryFacade {

    private final OrganizationRepository organizationRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeDepartmentRepository employeeDepartmentRepository;

    public OrganizationQueryFacadeImpl(
            OrganizationRepository organizationRepository,
            DepartmentRepository departmentRepository,
            EmployeeRepository employeeRepository,
            EmployeeDepartmentRepository employeeDepartmentRepository) {
        this.organizationRepository = organizationRepository;
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
        this.employeeDepartmentRepository = employeeDepartmentRepository;
    }

    @Override
    public Optional<OrganizationSnapshot> findOrganization(long tenantId, long organizationId) {
        return organizationRepository
                .findById(tenantId, organizationId)
                .map(OrganizationQueryFacadeImpl::toOrganizationSnapshot);
    }

    @Override
    public Optional<EmployeeSnapshot> findEmployee(long tenantId, long employeeId) {
        return employeeRepository
                .findByTenantAndId(tenantId, employeeId)
                .map(employee -> toEmployeeSnapshot(tenantId, employee));
    }

    @Override
    public Optional<EmployeeSnapshot> findEmployeeByUserId(long tenantId, String userId) {
        return employeeRepository
                .findByUserId(tenantId, userId)
                .map(employee -> toEmployeeSnapshot(tenantId, employee));
    }

    @Override
    public List<DepartmentSnapshot> listDepartments(long tenantId, long organizationId) {
        return departmentRepository.findByOrganization(tenantId, organizationId).stream()
                .sorted(DEPARTMENT_ORDER)
                .map(OrganizationQueryFacadeImpl::toDepartmentSnapshot)
                .toList();
    }

    @Override
    public List<DepartmentSnapshot> listSubtree(
            long tenantId, long organizationId, long departmentId) {
        return departmentRepository
                .findById(tenantId, organizationId, departmentId)
                .map(root -> departmentRepository
                        .findSubtree(tenantId, organizationId, root.getPath()).stream()
                        .sorted(DEPARTMENT_ORDER)
                        .map(OrganizationQueryFacadeImpl::toDepartmentSnapshot)
                        .toList())
                .orElseGet(List::of);
    }

    @Override
    public List<Long> listEmployeeIdsByDepartment(long tenantId, long departmentId) {
        return departmentRepository
                .findByTenantAndId(tenantId, departmentId)
                .map(department -> employeeDepartmentRepository.findEmployeeIdsByDepartment(
                        tenantId, department.getOrganizationId(), departmentId))
                .orElseGet(List::of);
    }

    @Override
    public boolean isActiveEmployee(long tenantId, long employeeId) {
        return employeeRepository
                .findByTenantAndId(tenantId, employeeId)
                .map(employee -> employee.getStatus() == EmployeeStatus.ACTIVE)
                .orElse(false);
    }

    // ------------------------------------------------------------ 内部

    /** 部门快照的统一排序：先层级，再同级排序值，最后主键。 */
    private static final Comparator<Department> DEPARTMENT_ORDER =
            Comparator.comparingInt(Department::getLevel)
                    .thenComparingInt(Department::getSortOrder)
                    .thenComparing(Department::getId);

    private static OrganizationSnapshot toOrganizationSnapshot(Organization organization) {
        return new OrganizationSnapshot(
                organization.getId(),
                organization.getTenantId(),
                organization.getCode().value(),
                organization.getName().value(),
                organization.getShortName() == null
                        ? null
                        : organization.getShortName().value(),
                organization.getStatus().name(),
                organization.isActive(),
                organization.getCreatedAt());
    }

    private EmployeeSnapshot toEmployeeSnapshot(long tenantId, Employee employee) {
        Long primaryDepartmentId = employeeDepartmentRepository
                .findPrimaryByEmployee(tenantId, employee.getOrganizationId(), employee.getId())
                .map(EmployeeDepartment::getDepartmentId)
                .orElse(null);

        return new EmployeeSnapshot(
                employee.getId(),
                employee.getTenantId(),
                employee.getOrganizationId(),
                employee.getUserId(),
                employee.getEmployeeNo().value(),
                employee.getName().value(),
                employee.getEmail() == null ? null : employee.getEmail().value(),
                employee.getPhone() == null ? null : employee.getPhone().value(),
                employee.getPositionId(),
                employee.getStatus().name(),
                employee.getStatus() == EmployeeStatus.ACTIVE,
                employee.getHiredAt(),
                employee.getResignedAt(),
                primaryDepartmentId);
    }

    private static DepartmentSnapshot toDepartmentSnapshot(Department department) {
        return new DepartmentSnapshot(
                department.getId(),
                department.getTenantId(),
                department.getOrganizationId(),
                department.getParentId(),
                department.getPath().value(),
                department.getLevel(),
                department.getCode().value(),
                department.getName().value(),
                department.getStatus().name(),
                department.getLeaderEmployeeId());
    }
}
