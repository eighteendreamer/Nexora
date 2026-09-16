package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.RoleMenuEntityTableDef.ROLE_MENU_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.RoleMenuEntity;
import com.nexora.iam.adapter.output.persistence.mapper.RoleMenuMapper;
import com.nexora.iam.domain.repository.RoleMenuRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Repository;

/**
 * 角色-菜单可见性仓储实现（MyBatis-Flex）。
 *
 * <p>与角色-权限点同理，采用<strong>全量替换</strong>语义。
 */
@Repository
public class RoleMenuRepositoryImpl implements RoleMenuRepository {

    private final RoleMenuMapper roleMenuMapper;

    public RoleMenuRepositoryImpl(RoleMenuMapper roleMenuMapper) {
        this.roleMenuMapper = roleMenuMapper;
    }

    @Override
    public void replace(long tenantId, long roleId, Collection<Long> menuIds) {
        roleMenuMapper.deleteByQuery(QueryWrapper.create()
                .where(ROLE_MENU_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_MENU_ENTITY.ROLE_ID.eq(roleId)));
        if (menuIds == null || menuIds.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        Set<Long> distinct = new LinkedHashSet<>(menuIds);
        for (Long menuId : distinct) {
            RoleMenuEntity entity = new RoleMenuEntity();
            entity.setTenantId(tenantId);
            entity.setRoleId(roleId);
            entity.setMenuId(menuId);
            entity.setCreatedAt(now);
            roleMenuMapper.insert(entity);
        }
    }

    @Override
    public List<Long> findMenuIdsByRole(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_MENU_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_MENU_ENTITY.ROLE_ID.eq(roleId));
        return roleMenuMapper.selectListByQuery(wrapper).stream()
                .map(RoleMenuEntity::getMenuId)
                .distinct()
                .toList();
    }

    @Override
    public List<Long> findMenuIdsByRoles(long tenantId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_MENU_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_MENU_ENTITY.ROLE_ID.in(roleIds));
        return roleMenuMapper.selectListByQuery(wrapper).stream()
                .map(RoleMenuEntity::getMenuId)
                .distinct()
                .toList();
    }
}
