package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.RolePermissionEntityTableDef.ROLE_PERMISSION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.RolePermissionEntity;
import com.nexora.iam.adapter.output.persistence.mapper.RolePermissionMapper;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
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
 *
 * <p><strong>内置角色的权限从平台保留租户继承</strong>：7 个内置角色存放在
 * {@code tenant_id = 0}，而 {@code RoleRepositoryImpl} 让租户能看到它们。
 * 因此租户侧解析角色时不能只按自己的 {@code tenant_id} 查权限——那样一个权限点都查不到，
 * 内置角色会「有角色、无权限」而静默失效（权限拦截关闭时完全看不出来）。
 *
 * <p>回退规则是<strong>按角色覆盖</strong>而非简单并集：某角色在本租户有记录时
 * 只取本租户的（对应决策 D16「内置角色权限点可被裁剪」——裁剪后不能把平台默认值
 * 再并回来，否则越裁越多）；没有本租户记录的角色才回退到平台默认。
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
        return findByRoles(tenantId, List.of(roleId));
    }

    @Override
    public List<PermissionCode> findByRoles(long tenantId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        Set<Long> distinctRoleIds = new LinkedHashSet<>(roleIds);
        List<RolePermissionEntity> own = selectByRoleIds(tenantId, distinctRoleIds);
        if (tenantId == Role.PLATFORM_TENANT_ID) {
            return toCodes(own);
        }

        // 本租户已配置权限点的角色以本租户为准（裁剪语义），其余回退平台默认
        Set<Long> overridden = new LinkedHashSet<>();
        own.forEach(entity -> overridden.add(entity.getRoleId()));
        List<Long> inherited =
                distinctRoleIds.stream().filter(roleId -> !overridden.contains(roleId)).toList();

        Set<PermissionCode> codes = new LinkedHashSet<>(toCodes(own));
        if (!inherited.isEmpty()) {
            codes.addAll(toCodes(selectByRoleIds(Role.PLATFORM_TENANT_ID, inherited)));
        }
        return List.copyOf(codes);
    }

    @Override
    public long countByPermission(String permissionCode) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_PERMISSION_ENTITY.PERMISSION_CODE.eq(permissionCode));
        return rolePermissionMapper.selectCountByQuery(wrapper);
    }

    private List<RolePermissionEntity> selectByRoleIds(long tenantId, Collection<Long> roleIds) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_PERMISSION_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_PERMISSION_ENTITY.ROLE_ID.in(roleIds))
                .orderBy(ROLE_PERMISSION_ENTITY.ROLE_ID.asc())
                .orderBy(ROLE_PERMISSION_ENTITY.PERMISSION_CODE.asc());
        return rolePermissionMapper.selectListByQuery(wrapper);
    }

    private static List<PermissionCode> toCodes(List<RolePermissionEntity> entities) {
        return entities.stream()
                .map(entity -> PermissionCode.of(entity.getPermissionCode()))
                .toList();
    }
}
