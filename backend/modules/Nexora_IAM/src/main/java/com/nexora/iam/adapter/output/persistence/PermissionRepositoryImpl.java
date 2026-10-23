package com.nexora.iam.adapter.output.persistence;

import static com.nexora.iam.adapter.output.persistence.entity.table.PermissionEntityTableDef.PERMISSION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.iam.adapter.output.persistence.entity.PermissionEntity;
import com.nexora.iam.adapter.output.persistence.mapper.PermissionMapper;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.repository.PermissionRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 权限点仓储实现（MyBatis-Flex）。
 *
 * <p>主键是业务编码，因此 upsert 的实现是「按编码查一次，有则更新、无则插入」。
 * 权限点数量有限（各模块声明的静态清单），这条路径只在应用启动时执行，
 * 不在请求热路径上，因此不做批量 SQL 优化。
 */
@Repository
public class PermissionRepositoryImpl implements PermissionRepository {

    private final PermissionMapper permissionMapper;

    public PermissionRepositoryImpl(PermissionMapper permissionMapper) {
        this.permissionMapper = permissionMapper;
    }

    @Override
    public Optional<Permission> findByCode(PermissionCode code) {
        QueryWrapper wrapper = QueryWrapper.create().where(PERMISSION_ENTITY.CODE.eq(code.value()));
        return Optional.ofNullable(permissionMapper.selectOneByQuery(wrapper))
                .map(PermissionRepositoryImpl::toDomain);
    }

    @Override
    public List<Permission> findAll() {
        QueryWrapper wrapper = QueryWrapper.create()
                .orderBy(PERMISSION_ENTITY.RESOURCE.asc(), PERMISSION_ENTITY.CODE.asc());
        return permissionMapper.selectListByQuery(wrapper).stream()
                .map(PermissionRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public boolean existsByCode(PermissionCode code) {
        QueryWrapper wrapper = QueryWrapper.create().where(PERMISSION_ENTITY.CODE.eq(code.value()));
        return permissionMapper.selectCountByQuery(wrapper) > 0L;
    }

    @Override
    public void register(Collection<Permission> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        for (Permission permission : permissions) {
            PermissionEntity existing = permissionMapper.selectOneByQuery(
                    QueryWrapper.create().where(PERMISSION_ENTITY.CODE.eq(permission.codeValue())));
            if (existing == null) {
                PermissionEntity entity = toEntity(permission);
                entity.setCreatedAt(now);
                entity.setUpdatedAt(now);
                permissionMapper.insert(entity);
            } else {
                existing.setResource(permission.resource());
                existing.setAction(permission.action());
                existing.setDescription(permission.description());
                existing.setHighRisk(permission.highRisk());
                existing.setUpdatedAt(now);
                // ⚠️ 显式 `false`（不忽略 null）：`description` 可空，
                //    用默认重载会把「清空描述」静默丢掉（同 `DepartmentRepositoryImpl.save`）。
                permissionMapper.update(existing, false);
            }
        }
    }

    private static PermissionEntity toEntity(Permission permission) {
        PermissionEntity entity = new PermissionEntity();
        entity.setCode(permission.codeValue());
        entity.setResource(permission.resource());
        entity.setAction(permission.action());
        entity.setDescription(permission.description());
        entity.setHighRisk(permission.highRisk());
        return entity;
    }

    private static Permission toDomain(PermissionEntity entity) {
        return new Permission(
                PermissionCode.of(entity.getCode()),
                entity.getResource(),
                entity.getAction(),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getHighRisk()));
    }
}
