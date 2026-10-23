package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.EmployeeDepartmentEntityTableDef.EMPLOYEE_DEPARTMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.organization.adapter.output.persistence.entity.EmployeeDepartmentEntity;
import com.nexora.organization.adapter.output.persistence.mapper.EmployeeDepartmentMapper;
import com.nexora.organization.domain.model.EmployeeDepartment;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 员工-部门关系仓储实现（MyBatis-Flex）。
 *
 * <p>所有查询强制同时携带 {@code tenantId} 与 {@code organizationId}。
 * 「一名员工最多一个主部门」由数据库部分唯一索引 {@code uk_emp_dept_primary}
 * 兜底，本层不做额外校验。
 */
@Repository
public class EmployeeDepartmentRepositoryImpl implements EmployeeDepartmentRepository {

    private final EmployeeDepartmentMapper employeeDepartmentMapper;

    public EmployeeDepartmentRepositoryImpl(EmployeeDepartmentMapper employeeDepartmentMapper) {
        this.employeeDepartmentMapper = employeeDepartmentMapper;
    }

    @Override
    public EmployeeDepartment save(EmployeeDepartment relation) {
        EmployeeDepartmentEntity entity = toEntity(relation);
        if (entity.getId() == null) {
            employeeDepartmentMapper.insert(entity);
            relation.assignId(entity.getId());
        } else {
            employeeDepartmentMapper.update(entity, false);
        }
        return relation;
    }

    @Override
    public Optional<EmployeeDepartment> findByEmployeeAndDepartment(
            long tenantId, long organizationId, long employeeId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.DEPARTMENT_ID.eq(departmentId));
        return Optional.ofNullable(employeeDepartmentMapper.selectOneByQuery(wrapper))
                .map(EmployeeDepartmentRepositoryImpl::toDomain);
    }

    @Override
    public List<EmployeeDepartment> findByEmployee(
            long tenantId, long organizationId, long employeeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .orderBy(EMPLOYEE_DEPARTMENT_ENTITY.PRIMARY.desc())
                .orderBy(EMPLOYEE_DEPARTMENT_ENTITY.ID.asc());
        return employeeDepartmentMapper.selectListByQuery(wrapper).stream()
                .map(EmployeeDepartmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public Optional<EmployeeDepartment> findPrimaryByEmployee(
            long tenantId, long organizationId, long employeeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.PRIMARY.eq(true));
        return Optional.ofNullable(employeeDepartmentMapper.selectOneByQuery(wrapper))
                .map(EmployeeDepartmentRepositoryImpl::toDomain);
    }

    @Override
    public List<EmployeeDepartment> findByDepartment(
            long tenantId, long organizationId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.DEPARTMENT_ID.eq(departmentId))
                .orderBy(EMPLOYEE_DEPARTMENT_ENTITY.ID.asc());
        return employeeDepartmentMapper.selectListByQuery(wrapper).stream()
                .map(EmployeeDepartmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByDepartment(long tenantId, long organizationId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.DEPARTMENT_ID.eq(departmentId));
        return employeeDepartmentMapper.selectCountByQuery(wrapper);
    }

    @Override
    public List<Long> findEmployeeIdsByDepartment(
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

    @Override
    public boolean delete(long tenantId, long organizationId, long employeeId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(EMPLOYEE_DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.EMPLOYEE_ID.eq(employeeId))
                .and(EMPLOYEE_DEPARTMENT_ENTITY.DEPARTMENT_ID.eq(departmentId));
        return employeeDepartmentMapper.deleteByQuery(wrapper) > 0;
    }

    private static EmployeeDepartmentEntity toEntity(EmployeeDepartment relation) {
        EmployeeDepartmentEntity entity = new EmployeeDepartmentEntity();
        entity.setId(relation.getId());
        entity.setTenantId(relation.getTenantId());
        entity.setOrganizationId(relation.getOrganizationId());
        entity.setEmployeeId(relation.getEmployeeId());
        entity.setDepartmentId(relation.getDepartmentId());
        entity.setPrimary(relation.isPrimary());
        entity.setJoinedAt(relation.getJoinedAt());
        entity.setCreatedAt(relation.getCreatedAt());
        entity.setCreatedBy(relation.getCreatedBy());
        entity.setUpdatedAt(relation.getUpdatedAt());
        entity.setUpdatedBy(relation.getUpdatedBy());
        return entity;
    }

    private static EmployeeDepartment toDomain(EmployeeDepartmentEntity entity) {
        return EmployeeDepartment.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                entity.getEmployeeId(),
                entity.getDepartmentId(),
                Boolean.TRUE.equals(entity.getPrimary()),
                entity.getJoinedAt(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
