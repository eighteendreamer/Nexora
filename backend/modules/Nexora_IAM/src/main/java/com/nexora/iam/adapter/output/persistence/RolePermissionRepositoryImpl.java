package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.RolePermissionEntityTableDef.ROLE_PERMISSION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.RolePermissionEntity;
import com.nexora.iam.adapter.output.persistence.mapper.RolePermissionMapper;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Repository;

/**
 * 角色-权限点仓储实现（MyBatis-Flex）。
 *
 * <p>{@link #replace(long, long, Collection)} 是<strong>全量替换</strong>：
 * 先删除该角色的全部关联，再插入新集合，整个过程在同一事务内，
 * 外部读不到中间态。用替换而非增量，是因为「一次提交一个完整集合」
 * 比「逐个增删」更容易审计与回滚（决策 D27）。
 */
@Repository
public class RolePermissionRepositoryImpl implements RolePermissionRepository {

    private final RolePermissionMapper rolePermissionMapper;

    public RolePermissionRepositoryImpl(RolePermissionMapper rolePermissionMapper) {
        this.rolePermissionMapper = rolePermissionMapper;
    }

    @Override
    public void replace(long tenantId, long roleId, Collection<PermissionCode> permissions) {
        rolePermissionMapper.deleteByQuery(QueryWrapper.create()
                .where(ROLE_PERMISSION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_PERMISSION_ENTITY.ROLE_ID.eq(roleId)));
        if (permissions == null || permissions.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        Set<String> distinct = new LinkedHashSet<>();
        permissions.forEach(code -> distinct.add(code.value()));
        for (String code : distinct) {
            RolePermissionEntity entity = new RolePermissionEntity();
            entity.setTenantId(tenantId);
            entity.setRoleId(roleId);
            entity.setPermissionCode(code);
            entity.setCreatedAt(now);
            rolePermissionMapper.insert(entity);
        }
    }

    @Override
    public List<PermissionCode> findByRole(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_PERMISSION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_PERMISSION_ENTITY.ROLE_ID.eq(roleId))
                .orderBy(ROLE_PERMISSION_ENTITY.PERMISSION_CODE.asc());
        return rolePermissionMapper.selectListByQuery(wrapper).stream()
                .map(entity -> PermissionCode.of(entity.getPermissionCode()))
                .toList();
    }

    @Override
    public List<PermissionCode> findByRoles(long tenantId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_PERMISSION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_PERMISSION_ENTITY.ROLE_ID.in(roleIds));
        return rolePermissionMapper.selectListByQuery(wrapper).stream()
                .map(entity -> PermissionCode.of(entity.getPermissionCode()))
                .toList();
    }

    @Override
    public long countByPermission(String permissionCode) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_PERMISSION_ENTITY.PERMISSION_CODE.eq(permissionCode));
        return rolePermissionMapper.selectCountByQuery(wrapper);
    }
}
