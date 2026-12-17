package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.UserRoleEntityTableDef.USER_ROLE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.UserRoleEntity;
import com.nexora.iam.adapter.output.persistence.mapper.UserRoleMapper;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 用户-角色分配仓储实现（MyBatis-Flex）。
 *
 * <p>所有查询强制携带 {@code tenantId}：关联表自身带租户，防止跨租户串联。
 * {@link #findByUser(long, long)} 是权限判定热路径，命中
 * {@code idx_iam_user_role_user}。
 */
@Repository
public class UserRoleRepositoryImpl implements UserRoleRepository {

    private final UserRoleMapper userRoleMapper;

    public UserRoleRepositoryImpl(UserRoleMapper userRoleMapper) {
        this.userRoleMapper = userRoleMapper;
    }

    @Override
    public UserRole save(UserRole userRole) {
        UserRoleEntity entity = toEntity(userRole);
        userRoleMapper.insert(entity);
        return new UserRole(
                entity.getId(),
                userRole.tenantId(),
                userRole.userId(),
                userRole.roleId(),
                userRole.scopeType(),
                userRole.scopeId(),
                userRole.dataScopeType(),
                userRole.dataScopeValue(),
                userRole.grantedAt(),
                userRole.grantedBy());
    }

    @Override
    public Optional<UserRole> findById(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.ID.eq(id))
                .and(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(userRoleMapper.selectOneByQuery(wrapper))
                .map(UserRoleRepositoryImpl::toDomain);
    }

    @Override
    public List<UserRole> findByUser(long tenantId, long userId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ROLE_ENTITY.USER_ID.eq(userId))
                .orderBy(USER_ROLE_ENTITY.ID.asc());
        return userRoleMapper.selectListByQuery(wrapper).stream()
                .map(UserRoleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<OrganizationRoleAssignment> findByOrganization(long tenantId, long organizationId) {
        return userRoleMapper.selectByOrganization(tenantId, organizationId, Role.PLATFORM_TENANT_ID);
    }

    @Override
    public List<UserRole> findByRole(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ROLE_ENTITY.ROLE_ID.eq(roleId))
                .orderBy(USER_ROLE_ENTITY.ID.asc());
        return userRoleMapper.selectListByQuery(wrapper).stream()
                .map(UserRoleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<UserRole> findByUserAndScope(
            long tenantId, long userId, RoleScope scope, long scopeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ROLE_ENTITY.USER_ID.eq(userId))
                .and(USER_ROLE_ENTITY.SCOPE_TYPE.eq(scope.name()))
                .and(USER_ROLE_ENTITY.SCOPE_ID.eq(scopeId))
                .orderBy(USER_ROLE_ENTITY.ID.asc());
        return userRoleMapper.selectListByQuery(wrapper).stream()
                .map(UserRoleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public int updateRoleId(long tenantId, long id, long newRoleId) {
        UserRoleEntity patch = new UserRoleEntity();
        patch.setRoleId(newRoleId);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.ID.eq(id))
                .and(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId));
        return userRoleMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public boolean existsByUserAndRole(long tenantId, long userId, long roleId, long scopeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ROLE_ENTITY.USER_ID.eq(userId))
                .and(USER_ROLE_ENTITY.ROLE_ID.eq(roleId))
                .and(USER_ROLE_ENTITY.SCOPE_ID.eq(scopeId));
        return userRoleMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public long countByRole(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(USER_ROLE_ENTITY.ROLE_ID.eq(roleId));
        return userRoleMapper.selectCountByQuery(wrapper);
    }

    @Override
    public void delete(long tenantId, long id) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(USER_ROLE_ENTITY.ID.eq(id))
                .and(USER_ROLE_ENTITY.TENANT_ID.eq(tenantId));
        userRoleMapper.deleteByQuery(wrapper);
    }

    private static UserRoleEntity toEntity(UserRole userRole) {
        UserRoleEntity entity = new UserRoleEntity();
        entity.setId(userRole.id());
        entity.setTenantId(userRole.tenantId());
        entity.setUserId(userRole.userId());
        entity.setRoleId(userRole.roleId());
        entity.setScopeType(userRole.scopeType().name());
        entity.setScopeId(userRole.scopeId());
        entity.setDataScopeType(userRole.dataScopeType().name());
        entity.setDataScopeValue(userRole.dataScopeValue());
        entity.setGrantedAt(userRole.grantedAt());
        entity.setGrantedBy(userRole.grantedBy());
        entity.setCreatedAt(userRole.grantedAt());
        entity.setCreatedBy(userRole.grantedBy());
        entity.setUpdatedAt(userRole.grantedAt());
        entity.setUpdatedBy(userRole.grantedBy());
        return entity;
    }

    private static UserRole toDomain(UserRoleEntity entity) {
        return UserRole.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                entity.getUserId(),
                entity.getRoleId(),
                RoleScope.valueOf(entity.getScopeType()),
                entity.getScopeId(),
                DataScopeType.valueOf(entity.getDataScopeType()),
                entity.getDataScopeValue(),
                entity.getGrantedAt(),
                entity.getGrantedBy());
    }
}
