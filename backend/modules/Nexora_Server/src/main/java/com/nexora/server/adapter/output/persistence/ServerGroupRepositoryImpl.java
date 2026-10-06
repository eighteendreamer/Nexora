package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerGroupEntityTableDef.SERVER_GROUP_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerGroupEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerGroupMapper;
import com.nexora.server.domain.model.ServerGroup;
import com.nexora.server.domain.repository.ServerGroupRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 服务器分组仓储实现。
 *
 * <p>⚠️ 与 {@code ServerRepositoryImpl} 同源的三条纪律：
 * {@code insert} 回填主键、版本递增只在一处、
 * {@code updateByQuery} 传 {@code ignoreNulls = false}（否则清空描述会被静默忽略）。
 */
@Repository
public class ServerGroupRepositoryImpl implements ServerGroupRepository {

    private final ServerGroupMapper serverGroupMapper;

    /**
     * 构造。
     *
     * @param serverGroupMapper 分组 Mapper
     */
    public ServerGroupRepositoryImpl(ServerGroupMapper serverGroupMapper) {
        this.serverGroupMapper = serverGroupMapper;
    }

    @Override
    public Optional<ServerGroup> findById(long tenantId, long id) {
        ServerGroupEntity entity = serverGroupMapper.selectOneByQuery(QueryWrapper.create()
                .where(SERVER_GROUP_ENTITY.ID.eq(id))
                .and(SERVER_GROUP_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(ServerGroupRepositoryImpl::toDomain);
    }

    @Override
    public List<ServerGroup> findAll(long tenantId) {
        return serverGroupMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_GROUP_ENTITY.TENANT_ID.eq(tenantId))
                        // 排序值相同是常态（默认都是 0），因此 id 参与排序给一个稳定顺序
                        .orderBy(SERVER_GROUP_ENTITY.SORT_ORDER.asc(), SERVER_GROUP_ENTITY.ID.asc()))
                .stream()
                .map(ServerGroupRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public ServerGroup insert(ServerGroup group) {
        ServerGroupEntity entity = toEntity(group);
        serverGroupMapper.insert(entity);
        // ⚠️ 回填主键
        return toDomain(entity);
    }

    @Override
    public Optional<ServerGroup> updateWithVersion(ServerGroup group) {
        if (group.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带分组标识（id 不能为空）");
        }
        long expectedVersion = group.version();
        ServerGroupEntity entity = toEntity(group);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_GROUP_ENTITY.ID.eq(group.id()))
                .and(SERVER_GROUP_ENTITY.TENANT_ID.eq(group.tenantId()))
                .and(SERVER_GROUP_ENTITY.VERSION.eq(expectedVersion));
        int rows = serverGroupMapper.updateByQuery(entity, false, wrapper);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    @Override
    public boolean delete(long tenantId, long id, long expectedVersion) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_GROUP_ENTITY.ID.eq(id))
                .and(SERVER_GROUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_GROUP_ENTITY.VERSION.eq(expectedVersion));
        return serverGroupMapper.deleteByQuery(wrapper) > 0;
    }

    @Override
    public boolean existsByName(long tenantId, String name, Long excludeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_GROUP_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_GROUP_ENTITY.NAME.eq(name));
        if (excludeId != null) {
            wrapper.and(SERVER_GROUP_ENTITY.ID.ne(excludeId));
        }
        return serverGroupMapper.selectCountByQuery(wrapper) > 0;
    }

    /**
     * 领域对象 → 实体。
     *
     * @param group 分组
     * @return 实体
     */
    private static ServerGroupEntity toEntity(ServerGroup group) {
        ServerGroupEntity entity = new ServerGroupEntity();
        entity.setId(group.id());
        entity.setTenantId(group.tenantId());
        entity.setName(group.name().value());
        entity.setDescription(group.description());
        entity.setSortOrder(group.sortOrder());
        entity.setVersion(group.version());
        entity.setCreatedAt(group.createdAt());
        entity.setCreatedBy(group.createdBy());
        entity.setUpdatedAt(group.updatedAt());
        entity.setUpdatedBy(group.updatedBy());
        return entity;
    }

    /**
     * 实体 → 领域对象（走 {@code restore}，避免构造器重置状态）。
     *
     * @param entity 实体
     * @return 分组
     */
    private static ServerGroup toDomain(ServerGroupEntity entity) {
        return ServerGroup.restore(
                entity.getId(), entity.getTenantId(), entity.getName(), entity.getDescription(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(), entity.getUpdatedAt(),
                entity.getCreatedBy(), entity.getUpdatedBy());
    }

}
