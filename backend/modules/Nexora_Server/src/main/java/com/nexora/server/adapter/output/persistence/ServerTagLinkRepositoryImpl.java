package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerTagLinkEntityTableDef.SERVER_TAG_LINK_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerTagLinkEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerTagLinkMapper;
import com.nexora.server.domain.repository.ServerTagLinkRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器 ↔ 标签关联仓储实现（整组替换）。
 *
 * <p>⚠️ {@code replaceForServer} 必须<strong>在同一事务内先删后插</strong> ——
 * 「先插后删」会在 {@code uk_server_tag_link} 上撞重复键冲突。
 */
@Repository
public class ServerTagLinkRepositoryImpl implements ServerTagLinkRepository {

    private final ServerTagLinkMapper serverTagLinkMapper;

    /**
     * 构造。
     *
     * @param serverTagLinkMapper 关联 Mapper
     */
    public ServerTagLinkRepositoryImpl(ServerTagLinkMapper serverTagLinkMapper) {
        this.serverTagLinkMapper = serverTagLinkMapper;
    }

    @Override
    public List<Long> findTagIdsByServerId(long tenantId, long serverId) {
        return serverTagLinkMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_TAG_LINK_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_TAG_LINK_ENTITY.SERVER_ID.eq(serverId)))
                .stream()
                .map(ServerTagLinkEntity::getTagId)
                .toList();
    }

    @Override
    public Map<Long, List<Long>> findTagIdsByServerIds(long tenantId, Collection<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Map.of();
        }
        List<ServerTagLinkEntity> rows = serverTagLinkMapper.selectListByQuery(QueryWrapper.create()
                .where(SERVER_TAG_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_TAG_LINK_ENTITY.SERVER_ID.in(serverIds)));

        Map<Long, List<Long>> result = new LinkedHashMap<>();
        for (Long serverId : serverIds) {
            // ⚠️ 预置空列表：没有标签的服务器也应当有一个空列表，
            //    否则调用方要判「key 不存在」与「列表为空」两种形态
            result.put(serverId, new ArrayList<>());
        }
        for (ServerTagLinkEntity row : rows) {
            result.computeIfAbsent(row.getServerId(), k -> new ArrayList<>()).add(row.getTagId());
        }
        return result;
    }

    @Override
    @Transactional
    public void replaceForServer(long tenantId, long serverId, Collection<Long> tagIds) {
        // ① 先删
        serverTagLinkMapper.deleteByQuery(QueryWrapper.create()
                .where(SERVER_TAG_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_TAG_LINK_ENTITY.SERVER_ID.eq(serverId)));

        if (tagIds == null || tagIds.isEmpty()) {
            return;
        }
        // ② 后插（去重：同一 tagId 传两次会撞主键）
        Collection<Long> distinct = new LinkedHashSet<>(tagIds);
        for (Long tagId : distinct) {
            ServerTagLinkEntity entity = new ServerTagLinkEntity();
            entity.setTenantId(tenantId);
            entity.setServerId(serverId);
            entity.setTagId(tagId);
            serverTagLinkMapper.insert(entity);
        }
    }

    @Override
    public long countByTagId(long tenantId, long tagId) {
        return serverTagLinkMapper.selectCountByQuery(QueryWrapper.create()
                .where(SERVER_TAG_LINK_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_TAG_LINK_ENTITY.TAG_ID.eq(tagId)));
    }
}
