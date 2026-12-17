package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.RoleEntityTableDef.ROLE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.RoleEntity;
import com.nexora.iam.adapter.output.persistence.mapper.RoleMapper;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.RoleStatus;
import com.nexora.iam.domain.repository.RoleRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 角色仓储实现（MyBatis-Flex）。
 *
 * <p><strong>内置角色可见性</strong>：7 个内置角色存放在 {@code tenant_id = 0}
 * （平台保留），因此按标识 / 编码查询与批量查询的过滤条件是
 * {@code tenant_id IN (tenantId, 0)}——既能看到自己的自定义角色与平台内置角色，
 * 又看不到其它租户的角色。
 */
@Repository
public class RoleRepositoryImpl implements RoleRepository {

    private final RoleMapper roleMapper;

    public RoleRepositoryImpl(RoleMapper roleMapper) {
        this.roleMapper = roleMapper;
    }

    @Override
    public Role save(Role role) {
        RoleEntity entity = toEntity(role);
        if (entity.getId() == null) {
            roleMapper.insert(entity);
            role.assignId(entity.getId());
        } else {
            roleMapper.update(entity, false);
        }
        return role;
    }

    @Override
    public Optional<Role> findById(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.ID.eq(roleId))
                .and(ROLE_ENTITY.TENANT_ID.in(visibleTenants(tenantId)));
        return Optional.ofNullable(roleMapper.selectOneByQuery(wrapper))
                .map(RoleRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Role> findOwnedById(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.ID.eq(roleId))
                .and(ROLE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(roleMapper.selectOneByQuery(wrapper))
                .map(RoleRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Role> findByCode(long tenantId, RoleCode code) {
        // ⚠️⚠️ **本租户优先，其次平台模板**（{@code PROGRESS.md} §M03 写明的语义：
        //    「本租户已配置权限点的角色以本租户为准（保住 D16 裁剪语义），其余回退平台默认」）。
        //
        //    为什么不能一条 SQL 查完：`visibleTenants` 会同时匹配「本租户副本」与「模板」两行，
        //    而 `selectOneByQuery` 返回哪一行是**实现细节** ——
        //    那意味着「同一个用户的有效权限」可能随行顺序变化（不确定的权限集本身就是安全问题），
        //    且拿模板行去写授权会污染模板（越权面）。
        //    → 显式两步：先查自己的，没有再回退模板。顺序在代码里看得见。
        Optional<Role> owned = findOwnedByCode(tenantId, code);
        if (owned.isPresent()) {
            return owned;
        }
        if (tenantId == Role.PLATFORM_TENANT_ID) {
            return Optional.empty();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.TENANT_ID.eq(Role.PLATFORM_TENANT_ID))
                .and(ROLE_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(roleMapper.selectOneByQuery(wrapper))
                .map(RoleRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Role> findOwnedByCode(long tenantId, RoleCode code) {
        // ⚠️ 只查 tenant_id = 本租户（**不**回落平台模板）—— 见接口注释
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(roleMapper.selectOneByQuery(wrapper))
                .map(RoleRepositoryImpl::toDomain);
    }

    @Override
    public boolean existsByCode(long tenantId, RoleCode code) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.TENANT_ID.in(visibleTenants(tenantId)))
                .and(ROLE_ENTITY.CODE.eq(code.value()));
        return roleMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public List<Role> findAll(long tenantId, RoleScope scope) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.TENANT_ID.in(visibleTenants(tenantId)));
        if (scope != null) {
            wrapper.and(ROLE_ENTITY.SCOPE.eq(scope.name()));
        }
        wrapper.orderBy(ROLE_ENTITY.SCOPE.asc(), ROLE_ENTITY.CODE.asc());
        return roleMapper.selectListByQuery(wrapper).stream()
                .map(RoleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public List<Role> findByIds(long tenantId, Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.ID.in(roleIds))
                .and(ROLE_ENTITY.TENANT_ID.in(visibleTenants(tenantId)));
        return roleMapper.selectListByQuery(wrapper).stream()
                .map(RoleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public void delete(long tenantId, long roleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_ENTITY.ID.eq(roleId))
                .and(ROLE_ENTITY.TENANT_ID.eq(tenantId));
        roleMapper.deleteByQuery(wrapper);
    }

    /** 可见租户：本租户 + 平台保留（内置角色）。 */
    private static List<Long> visibleTenants(long tenantId) {
        return tenantId == Role.PLATFORM_TENANT_ID
                ? List.of(Role.PLATFORM_TENANT_ID)
                : List.of(tenantId, Role.PLATFORM_TENANT_ID);
    }

    private static RoleEntity toEntity(Role role) {
        RoleEntity entity = new RoleEntity();
        entity.setId(role.getId());
        entity.setTenantId(role.getTenantId());
        entity.setCode(role.getCode().value());
        entity.setName(role.getName().value());
        entity.setScope(role.getScope().name());
        entity.setDescription(role.getDescription());
        entity.setBuiltIn(role.isBuiltIn());
        entity.setStatus(role.getStatus().name());
        entity.setVersion(role.getVersion());
        entity.setCreatedAt(role.getCreatedAt());
        entity.setCreatedBy(role.getCreatedBy());
        entity.setUpdatedAt(role.getUpdatedAt());
        entity.setUpdatedBy(role.getUpdatedBy());
        return entity;
    }

    private static Role toDomain(RoleEntity entity) {
        return Role.rehydrate(
                entity.getId(),
                entity.getTenantId(),
                RoleCode.of(entity.getCode()),
                RoleName.of(entity.getName()),
                RoleScope.valueOf(entity.getScope()),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getBuiltIn()),
                RoleStatus.valueOf(entity.getStatus()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
