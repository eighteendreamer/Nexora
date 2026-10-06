package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerPortEntityTableDef.SERVER_PORT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerPortEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerPortMapper;
import com.nexora.server.domain.repository.ServerPortRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * 服务器监听端口仓储实现（整组替换）。
 *
 * <p>⚠️ {@code replaceForServer} 必须<strong>在同一事务内先删后插</strong> ——
 * 「先插后删」会在 {@code uk_server_port} 上撞重复键。
 */
@Repository
public class ServerPortRepositoryImpl implements ServerPortRepository {

    private final ServerPortMapper serverPortMapper;

    /**
     * 构造。
     *
     * @param serverPortMapper 端口 Mapper
     */
    public ServerPortRepositoryImpl(ServerPortMapper serverPortMapper) {
        this.serverPortMapper = serverPortMapper;
    }

    @Override
    public List<PortView> findByServerId(long tenantId, long serverId) {
        return serverPortMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_PORT_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_PORT_ENTITY.SERVER_ID.eq(serverId))
                        .orderBy(SERVER_PORT_ENTITY.PORT.asc()))
                .stream()
                .map(ServerPortRepositoryImpl::toView)
                .toList();
    }

    @Override
    public Map<Long, List<PortView>> findByServerIds(long tenantId, Collection<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Map.of();
        }
        List<ServerPortEntity> rows = serverPortMapper.selectListByQuery(QueryWrapper.create()
                .where(SERVER_PORT_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_PORT_ENTITY.SERVER_ID.in(serverIds))
                .orderBy(SERVER_PORT_ENTITY.PORT.asc()));

        Map<Long, List<PortView>> result = new LinkedHashMap<>();
        for (Long serverId : serverIds) {
            result.put(serverId, new ArrayList<>());
        }
        for (ServerPortEntity row : rows) {
            result.computeIfAbsent(row.getServerId(), k -> new ArrayList<>()).add(toView(row));
        }
        return result;
    }

    @Override
    @Transactional
    public void replaceForServer(long tenantId, long serverId, Collection<PortView> ports) {
        serverPortMapper.deleteByQuery(QueryWrapper.create()
                .where(SERVER_PORT_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_PORT_ENTITY.SERVER_ID.eq(serverId)));

        if (ports == null || ports.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        // 去重：同一 (port, protocol) 传两次会撞 uk_server_port
        Collection<String> seen = new LinkedHashSet<>();
        for (PortView view : ports) {
            if (!seen.add(view.port() + "/" + view.protocol())) {
                continue;
            }
            ServerPortEntity entity = new ServerPortEntity();
            entity.setTenantId(tenantId);
            entity.setServerId(serverId);
            entity.setPort(view.port());
            entity.setProtocol(view.protocol());
            entity.setBindAddress(view.bindAddress());
            entity.setProcessName(view.processName());
            entity.setObservedAt(now);
            serverPortMapper.insert(entity);
        }
    }

    /**
     * 实体 → 读模型。
     *
     * @param entity 实体
     * @return 读模型
     */
    private static PortView toView(ServerPortEntity entity) {
        return new PortView(
                entity.getPort() == null ? 0 : entity.getPort(),
                entity.getProtocol(),
                entity.getBindAddress(),
                entity.getProcessName());
    }
}
