package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.RoleInheritanceEntityTableDef.ROLE_INHERITANCE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.RoleInheritanceEntity;
import com.nexora.iam.adapter.output.persistence.mapper.RoleInheritanceMapper;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 角色继承仓储实现（MyBatis-Flex）。
 *
 * <p>写入前不做存在性校验：唯一约束 {@code uk_iam_role_inheritance} 会拒绝重复，
 * 由调用方（应用层）先行判断，避免在仓储里混入业务判断。
 */
@Repository
public class RoleInheritanceRepositoryImpl implements RoleInheritanceRepository {

    private final RoleInheritanceMapper roleInheritanceMapper;

    public RoleInheritanceRepositoryImpl(RoleInheritanceMapper roleInheritanceMapper) {
        this.roleInheritanceMapper = roleInheritanceMapper;
    }

    @Override
    public void save(long tenantId, long childRoleId, long parentRoleId) {
        RoleInheritanceEntity entity = new RoleInheritanceEntity();
        entity.setTenantId(tenantId);
        entity.setChildRoleId(childRoleId);
        entity.setParentRoleId(parentRoleId);
        entity.setCreatedAt(Instant.now());
        roleInheritanceMapper.insert(entity);
    }

    @Override
    public List<Long> findParents(long tenantId, long childRoleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_INHERITANCE_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_INHERITANCE_ENTITY.CHILD_ROLE_ID.eq(childRoleId));
        return roleInheritanceMapper.selectListByQuery(wrapper).stream()
                .map(RoleInheritanceEntity::getParentRoleId)
                .distinct()
                .toList();
    }

    @Override
    public List<Long> findChildren(long tenantId, long parentRoleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_INHERITANCE_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_INHERITANCE_ENTITY.PARENT_ROLE_ID.eq(parentRoleId));
        return roleInheritanceMapper.selectListByQuery(wrapper).stream()
                .map(RoleInheritanceEntity::getChildRoleId)
                .distinct()
                .toList();
    }

    @Override
    public void delete(long tenantId, long childRoleId, long parentRoleId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ROLE_INHERITANCE_ENTITY.TENANT_ID.eq(tenantId))
                .and(ROLE_INHERITANCE_ENTITY.CHILD_ROLE_ID.eq(childRoleId))
                .and(ROLE_INHERITANCE_ENTITY.PARENT_ROLE_ID.eq(parentRoleId));
        roleInheritanceMapper.deleteByQuery(wrapper);
    }
}
