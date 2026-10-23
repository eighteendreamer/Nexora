package com.nexora.organization.adapter.output.persistence;

import static com.nexora.organization.adapter.output.persistence.entity.table.DepartmentEntityTableDef.DEPARTMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.organization.adapter.output.persistence.entity.DepartmentEntity;
import com.nexora.organization.adapter.output.persistence.mapper.DepartmentMapper;
import com.nexora.organization.domain.model.Department;
import com.nexora.organization.domain.model.DepartmentCode;
import com.nexora.organization.domain.model.DepartmentName;
import com.nexora.organization.domain.model.DepartmentPath;
import com.nexora.organization.domain.model.DepartmentStatus;
import com.nexora.organization.domain.repository.DepartmentRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 部门仓储实现（MyBatis-Flex）。
 *
 * <p>除 {@code findByTenantAndId}（见接口注释）外，所有查询强制同时携带
 * {@code tenantId} 与 {@code organizationId}——这是双层隔离在仓储层的强制手段，
 * 业务代码无法绕过（{@code 05-permission-matrix.md} §5）。
 *
 * <p>子树查询走 {@code path} 前缀匹配（{@code idx_department_path}），
 * 避免每次递归。
 */
@Repository
public class DepartmentRepositoryImpl implements DepartmentRepository {

    private final DepartmentMapper departmentMapper;

    public DepartmentRepositoryImpl(DepartmentMapper departmentMapper) {
        this.departmentMapper = departmentMapper;
    }

    @Override
    public Department save(Department department) {
        DepartmentEntity entity = toEntity(department);
        if (entity.getId() == null) {
            departmentMapper.insert(entity);
            department.assignId(entity.getId());
        } else {
            // ⚠️⚠️ **必须显式传 `false`**（= 不忽略 null），2026-10-23 实测修复：
            //    `BaseMapper.update(entity)` 是 MyBatis-Flex 的**默认重载**，语义是
            //    **只更新非 null 字段** —— 于是「移动部门到根」（`parent_id` 要置 null）
            //    会**静默无效**：`updated_at` 变了（说明 UPDATE 真执行了）、
            //    但 `parent_id` / `path` / `level` 一个都没写，接口却返回 200。
            //    现场证据：审计记 `SUCCEEDED`、库里 `parent_id` 仍是旧值、
            //    部门树里子部门仍挂在原来的父下。
            //    判据：**任何可能置空的列**都必须走 `ignoreNulls=false`。
            departmentMapper.update(entity, false);
        }
        return department;
    }

    @Override
    public Optional<Department> findById(long tenantId, long organizationId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.ID.eq(departmentId))
                .and(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return Optional.ofNullable(departmentMapper.selectOneByQuery(wrapper))
                .map(DepartmentRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Department> findByTenantAndId(long tenantId, long departmentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.ID.eq(departmentId))
                .and(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(departmentMapper.selectOneByQuery(wrapper))
                .map(DepartmentRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(long tenantId, long organizationId, DepartmentCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(DEPARTMENT_ENTITY.CODE.eq(code.value()));
        return departmentMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public List<Department> findByOrganization(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .orderBy(DEPARTMENT_ENTITY.LEVEL.asc())
                .orderBy(DEPARTMENT_ENTITY.SORT_ORDER.asc())
                .orderBy(DEPARTMENT_ENTITY.ID.asc());
        return departmentMapper.selectListByQuery(wrapper).stream()
                .map(DepartmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<Department> findSubtree(
            long tenantId, long organizationId, DepartmentPath pathPrefix) {
        // 物化路径以 / 结尾，因此前缀匹配即子树查询，且天然包含根节点自身
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId))
                .and(DEPARTMENT_ENTITY.PATH.like(pathPrefix.value() + "%"))
                .orderBy(DEPARTMENT_ENTITY.LEVEL.asc())
                .orderBy(DEPARTMENT_ENTITY.SORT_ORDER.asc())
                .orderBy(DEPARTMENT_ENTITY.ID.asc());
        return departmentMapper.selectListByQuery(wrapper).stream()
                .map(DepartmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<Department> findChildren(long tenantId, long organizationId, Long parentId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId));
        if (parentId == null) {
            wrapper.and(DEPARTMENT_ENTITY.PARENT_ID.isNull());
        } else {
            wrapper.and(DEPARTMENT_ENTITY.PARENT_ID.eq(parentId));
        }
        wrapper.orderBy(DEPARTMENT_ENTITY.SORT_ORDER.asc()).orderBy(DEPARTMENT_ENTITY.ID.asc());
        return departmentMapper.selectListByQuery(wrapper).stream()
                .map(DepartmentRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByOrganization(long tenantId, long organizationId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPARTMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPARTMENT_ENTITY.ORGANIZATION_ID.eq(organizationId));
        return departmentMapper.selectCountByQuery(wrapper);
    }

    private static DepartmentEntity toEntity(Department department) {
        DepartmentEntity entity = new DepartmentEntity();
        entity.setId(department.getId());
        entity.setTenantId(department.getTenantId());
        entity.setOrganizationId(department.getOrganizationId());
        entity.setParentId(department.getParentId());
        entity.setPath(department.getPath().value());
        entity.setLevel(department.getLevel());
        entity.setCode(department.getCode().value());
        entity.setName(department.getName().value());
        entity.setLeaderEmployeeId(department.getLeaderEmployeeId());
        entity.setSortOrder(department.getSortOrder());
        entity.setStatus(department.getStatus().name());
        entity.setVersion(department.getVersion());
        entity.setCreatedAt(department.getCreatedAt());
        entity.setCreatedBy(department.getCreatedBy());
        entity.setUpdatedAt(department.getUpdatedAt());
        entity.setUpdatedBy(department.getUpdatedBy());
        return entity;
    }

    private static Department toDomain(DepartmentEntity entity) {
        return Department.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getOrganizationId(),
                entity.getParentId(),
                DepartmentPath.of(entity.getPath()),
                entity.getLevel() == null ? 1 : entity.getLevel(),
                DepartmentCode.of(entity.getCode()),
                DepartmentName.of(entity.getName()),
                entity.getLeaderEmployeeId(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                DepartmentStatus.valueOf(entity.getStatus()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
