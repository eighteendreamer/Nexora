package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.EmployeeDepartmentEntityTableDef.EMPLOYEE_DEPARTMENT_ENTITY;
import static com.nexora.organization.adapter.output.persistence.entity.table.EmployeeEntityTableDef.EMPLOYEE_ENTITY;
import static com.nexora.organization.adapter.output.persistence.entity.table.EmployeeTeamEntityTableDef.EMPLOYEE_TEAM_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.pagination.PageSlice;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeDepartmentEntity;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeEntity;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeTeamEntity;
import com.nexora.organization.adapter.output.persistence.mapper.EmployeeDepartmentMapper;
import com.nexora.organization.adapter.output.persistence.mapper.EmployeeMapper;
import com.nexora.organization.adapter.output.persistence.mapper.EmployeeTeamMapper;
import com.nexora.organization.domain.model.Email;
import com.nexora.organization.domain.model.Employee;
import com.nexora.organization.domain.model.EmployeeName;
import com.nexora.organization.domain.model.EmployeeNo;
import com.nexora.organization.domain.model.EmployeeStatus;
import com.nexora.organization.domain.model.Phone;
import com.nexora.organization.domain.repository.EmployeeQuery;
import com.nexora.organization.domain.repository.EmployeeRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 员工仓储实现（MyBatis-Flex）。
 *
 * <p>除 {@code findByUserId} / {@code findByTenantAndId}（见接口注释）外，
 * 所有查询强制同时携带 {@code tenantId} 与 {@code organizationId}。
 *
 * <p>按部门/团队筛选时先经关系表解析出员工标识集合，再参与主查询。
 * 这里刻意不做 SQL 联表：关系表已带企业维度，两步查询的语义更直白，
 * 且与「一名员工可属多部门/多团队」的模型一致。
 */
@Repository
public class EmployeeRepositoryImpl implements EmployeeRepository {

    private final EmployeeMapper employeeMapper;
    private final EmployeeDepartmentMapper employeeDepartmentMapper;
    private final EmployeeTeamMapper employeeTeamMapper;

    public EmployeeRepositoryImpl(
            EmployeeMapper employeeMapper,
            EmployeeDepartmentMapper employeeDepartmentMapper,
            EmployeeTeamMapper employeeTeamMapper) {
        this.employeeMapper = employeeMapper;
        this.employeeDepartmentMapper = employeeDepartmentMapper;
        this.employeeTeamMapper = employeeTeamMapper;
    }

    @Override
    public Employee save(Employee employee) {
        EmployeeEntity entity = toEntity(employee);
        if (entity.getId() == null) {
            employeeMapper.insert(entity);
            employee.assignId(entity.getId());
        } else {
            employeeMapper.update(entity, false);
        }
        return employee;
    }

    @Override
    public Optional<Employee> findById(long tenantId, long organizationId, long employeeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.ID.eq(employeeId))
                .and(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return Optional.ofNullable(employeeMapper.selectOneByQuery(wrapper))
                .map(EmployeeRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Employee> findByTenantAndId(long tenantId, long employeeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.ID.eq(employeeId))
                .and(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(employeeMapper.selectOneByQuery(wrapper))
                .map(EmployeeRepositoryImpl::toDomain);
    }

    @Override
    public List<Employee> findByTenantAndIds(long tenantId, Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.ID.in(employeeIds));
        return employeeMapper.selectListByQuery(wrapper).stream()
                .map(EmployeeRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Optional<Employee> findByUserId(long tenantId, String userId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.USER_ID.eq(userId));
        return Optional.ofNullable(employeeMapper.selectOneByQuery(wrapper))
                .map(EmployeeRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByEmployeeNo(long tenantId, EmployeeNo employeeNo) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.EMPLOYEE_NO.eq(employeeNo.value()));
        return employeeMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public List<Employee> findByIds(long tenantId, long organizationId, List<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_ENTITY.ID.in(employeeIds));
        return employeeMapper.selectListByQuery(wrapper).stream()
                .map(EmployeeRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public PageSlice<Employee> page(
            long tenantId,
            long organizationId,
            EmployeeQuery query,
            int pageNumber,
            int pageSize) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.ORGANIZATION_ID.eq(organizationId));

        if (query.status() != null) {
            wrapper.and(EMPLOYEE_ENTITY.STATUS.eq(query.status().name()));
        }
        if (query.keyword() != null && !query.keyword().isBlank()) {
            String pattern = "%" + query.keyword().trim() + "%";
            wrapper.and(EMPLOYEE_ENTITY.EMPLOYEE_NO.like(pattern)
                    .or(EMPLOYEE_ENTITY.NAME.like(pattern)));
        }
        if (query.departmentId() != null) {
            List<Long> ids = employeeIdsByDepartment(tenantId, organizationId, query.departmentId());
            if (ids.isEmpty()) {
                return PageSlice.empty(pageNumber, pageSize);
            }
            wrapper.and(EMPLOYEE_ENTITY.ID.in(ids));
        }
        if (query.teamId() != null) {
            List<Long> ids = employeeIdsByTeam(tenantId, organizationId, query.teamId());
            if (ids.isEmpty()) {
                return PageSlice.empty(pageNumber, pageSize);
            }
            wrapper.and(EMPLOYEE_ENTITY.ID.in(ids));
        }
        wrapper.orderBy(EMPLOYEE_ENTITY.CREATED_AT.desc());

        Page<EmployeeEntity> page = employeeMapper.paginate(pageNumber, pageSize, wrapper);
        List<Employee> employees =
                page.getRecords().stream().map(EmployeeRepositoryImpl::toDomain).toList();
        return new PageSlice<>(employees, page.getTotalRow(), pageNumber, pageSize);
    }

    @Override
    public long countActiveByOrganization(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_ENTITY.STATUS.eq(EmployeeStatus.ACTIVE.name()));
        return employeeMapper.selectCountByQuery(wrapper);
    }

    private List<Long> employeeIdsByDepartment(
            long tenantId, long organizationId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .select(EMPLOYEE_DEPARTMENT_ENTITY.EMPLOYEE_ID)
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.DEPARTMENT_ID.eq(departmentId));
        List<Long> ids = new ArrayList<>();
        for (EmployeeDepartmentEntity row : employeeDepartmentMapper.selectListByQuery(wrapper)) {
            ids.add(row.getEmployeeId());
        }
        return ids;
    }

    private List<Long> employeeIdsByTeam(long tenantId, long organizationId, long teamId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .select(EMPLOYEE_TEAM_ENTITY.EMPLOYEE_ID)
                .where(EMPLOYEE_TEAM_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_TEAM_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_TEAM_ENTITY.TEAM_ID.eq(teamId));
        List<Long> ids = new ArrayList<>();
        for (EmployeeTeamEntity row : employeeTeamMapper.selectListByQuery(wrapper)) {
            ids.add(row.getEmployeeId());
        }
        return ids;
    }

    private static EmployeeEntity toEntity(Employee employee) {
        EmployeeEntity entity = new EmployeeEntity();
        entity.setId(employee.getId());
        entity.setTenantId(employee.getTenantId());
        entity.setOrganizationId(employee.getOrganizationId());
        entity.setUserId(employee.getUserId());
        entity.setEmployeeNo(employee.getEmployeeNo().value());
        entity.setName(employee.getName().value());
        entity.setEmail(employee.getEmail() == null ? null : employee.getEmail().value());
        entity.setPhone(employee.getPhone() == null ? null : employee.getPhone().value());
        entity.setPositionId(employee.getPositionId());
        entity.setStatus(employee.getStatus().name());
        entity.setHiredAt(employee.getHiredAt());
        entity.setResignedAt(employee.getResignedAt());
        entity.setVersion(employee.getVersion());
        entity.setCreatedAt(employee.getCreatedAt());
        entity.setCreatedBy(employee.getCreatedBy());
        entity.setUpdatedAt(employee.getUpdatedAt());
        entity.setUpdatedBy(employee.getUpdatedBy());
        entity.setEmploymentType(employee.getEmploymentType());
        entity.setWorkLocation(employee.getWorkLocation());
        entity.setManagerEmployeeId(employee.getManagerEmployeeId());
        return entity;
    }

    private static Employee toDomain(EmployeeEntity entity) {
        return Employee.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                entity.getUserId(),
                EmployeeNo.of(entity.getEmployeeNo()),
                EmployeeName.of(entity.getName()),
                Email.ofNullable(entity.getEmail()),
                Phone.ofNullable(entity.getPhone()),
                entity.getPositionId(),
                EmployeeStatus.valueOf(entity.getStatus()),
                entity.getHiredAt(),
                entity.getResignedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getEmploymentType(),
                entity.getWorkLocation(),
                entity.getManagerEmployeeId());
    }
}
