package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerTagEntityTableDef.SERVER_TAG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerTagEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerTagMapper;
import com.nexora.server.domain.model.ServerTag;
import com.nexora.server.domain.repository.ServerTagRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 服务器标签仓储实现。
 *
 * <p>⚠️ 删除是<strong>物理删除</strong>（标签不是业务实体）——
 * 关联行由库层的 {@code ON DELETE CASCADE} 一并删除。
 */
@Repository
public class ServerTagRepositoryImpl implements ServerTagRepository {

    private final ServerTagMapper serverTagMapper;

    /**
     * 构造。
     *
     * @param serverTagMapper 标签 Mapper
     */
    public ServerTagRepositoryImpl(ServerTagMapper serverTagMapper) {
        this.serverTagMapper = serverTagMapper;
    }

    @Override
    public Optional<ServerTag> findById(long tenantId, long id) {
        ServerTagEntity entity = serverTagMapper.selectOneByQuery(QueryWrapper.create()
                .where(SERVER_TAG_ENTITY.ID.eq(id))
                .and(SERVER_TAG_ENTITY.TENANT_ID.eq(tenantId)));
        return Optional.ofNullable(entity).map(ServerTagRepositoryImpl::toDomain);
    }

    @Override
    public List<ServerTag> findAll(long tenantId) {
        return serverTagMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_TAG_ENTITY.TENANT_ID.eq(tenantId))
                        .orderBy(SERVER_TAG_ENTITY.SORT_ORDER.asc(), SERVER_TAG_ENTITY.ID.asc()))
                .stream()
                .map(ServerTagRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public ServerTag insert(ServerTag tag) {
        ServerTagEntity entity = toEntity(tag);
        serverTagMapper.insert(entity);
        // ⚠️ 回填主键
        return toDomain(entity);
    }

    @Override
    public ServerTag update(ServerTag tag) {
        if (tag.id() == null) {
            throw new IllegalArgumentException("更新必须携带标签标识（id 不能为空）");
        }
        ServerTagEntity entity = toEntity(tag);
        // ⚠️ ignoreNulls = false：清空颜色要把列写成 NULL
        serverTagMapper.update(entity, false);
        return toDomain(entity);
    }

    @Override
    public void delete(long tenantId, long id) {
        // ⚠️ 带 tenantId 条件 —— 防「猜中 id 就能删别人的标签」
        serverTagMapper.deleteByQuery(QueryWrapper.create()
                .where(SERVER_TAG_ENTITY.ID.eq(id))
                .and(SERVER_TAG_ENTITY.TENANT_ID.eq(tenantId)));
    }

    @Override
    public boolean existsByName(long tenantId, String name, Long excludeId) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(SERVER_TAG_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_TAG_ENTITY.NAME.eq(name));
        if (excludeId != null) {
            wrapper.and(SERVER_TAG_ENTITY.ID.ne(excludeId));
        }
        return serverTagMapper.selectCountByQuery(wrapper) > 0;
    }

    /**
     * 领域对象 → 实体。
     *
     * @param tag 标签
     * @return 实体
     */
    private static ServerTagEntity toEntity(ServerTag tag) {
        ServerTagEntity entity = new ServerTagEntity();
        entity.setId(tag.id());
        entity.setTenantId(tag.tenantId());
        entity.setName(tag.name());
        entity.setColor(tag.color());
        entity.setSortOrder(tag.sortOrder());
        entity.setCreatedAt(tag.createdAt());
        entity.setCreatedBy(tag.createdBy());
        return entity;
    }

    /**
     * 实体 → 领域对象。
     *
     * @param entity 实体
     * @return 标签
     */
    private static ServerTag toDomain(ServerTagEntity entity) {
        return ServerTag.restore(
                entity.getId(), entity.getTenantId(), entity.getName(), entity.getColor(),
                entity.getSortOrder() == null ? 0 : entity.getSortOrder(),
                entity.getCreatedAt(), entity.getCreatedBy());
    }
}
