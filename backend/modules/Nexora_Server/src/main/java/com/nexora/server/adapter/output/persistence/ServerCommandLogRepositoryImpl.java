package com.nexora.server.adapter.output.persistence;

import static com.nexora.server.adapter.output.persistence.entity.table.ServerCommandLogEntityTableDef.SERVER_COMMAND_LOG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.server.adapter.output.persistence.entity.ServerCommandLogEntity;
import com.nexora.server.adapter.output.persistence.mapper.ServerCommandLogMapper;
import com.nexora.server.domain.repository.ServerCommandLogRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 命令执行日志仓储实现（只追加 + 滚动清理）。
 *
 * <p>⚠️ <strong>没有 update / deleteById</strong> —— 命令日志是审计性记录，
 * 改它等于<strong>篡改审计</strong>。唯一删除入口是 {@code deleteOlderThan}。
 *
 * <p>⚠️ <strong>{@code append} 必须回填主键</strong> —— 事件载荷需要
 * {@code commandLogId} 做幂等键（{@code 06-event-contract.md} §5.2）。
 */
@Repository
public class ServerCommandLogRepositoryImpl implements ServerCommandLogRepository {

    private final ServerCommandLogMapper serverCommandLogMapper;

    /**
     * 构造。
     *
     * @param serverCommandLogMapper 命令日志 Mapper
     */
    public ServerCommandLogRepositoryImpl(ServerCommandLogMapper serverCommandLogMapper) {
        this.serverCommandLogMapper = serverCommandLogMapper;
    }

    @Override
    public CommandLogView append(CommandLogView log) {
        ServerCommandLogEntity entity = toEntity(log);
        serverCommandLogMapper.insert(entity);
        // ⚠️ 回填主键（事件载荷的幂等键需要它）
        return toView(entity);
    }

    @Override
    public List<CommandLogView> findByServerId(long tenantId, long serverId, int offset, int limit) {
        return serverCommandLogMapper.selectListByQuery(QueryWrapper.create()
                        .where(SERVER_COMMAND_LOG_ENTITY.TENANT_ID.eq(tenantId))
                        .and(SERVER_COMMAND_LOG_ENTITY.SERVER_ID.eq(serverId))
                        // 命令历史按时间倒序（最近的在最上面）
                        .orderBy(SERVER_COMMAND_LOG_ENTITY.EXECUTED_AT.desc())
                        .limit(offset, limit))
                .stream()
                .map(ServerCommandLogRepositoryImpl::toView)
                .toList();
    }

    @Override
    public long countByServerId(long tenantId, long serverId) {
        return serverCommandLogMapper.selectCountByQuery(QueryWrapper.create()
                .where(SERVER_COMMAND_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(SERVER_COMMAND_LOG_ENTITY.SERVER_ID.eq(serverId)));
    }

    @Override
    public int deleteOlderThan(Instant before) {
        return serverCommandLogMapper.deleteByQuery(QueryWrapper.create()
                .where(SERVER_COMMAND_LOG_ENTITY.EXECUTED_AT.lt(before)));
    }

    /**
     * 读模型 → 实体。
     *
     * @param log 读模型
     * @return 实体
     */
    private static ServerCommandLogEntity toEntity(CommandLogView log) {
        ServerCommandLogEntity entity = new ServerCommandLogEntity();
        entity.setId(log.id());
        entity.setTenantId(log.tenantId());
        entity.setServerId(log.serverId());
        entity.setCommandSha256(log.commandSha256());
        entity.setCommandDigest(log.commandDigest());
        entity.setExitCode(log.exitCode());
        entity.setDurationMs(log.durationMs());
        entity.setOutputBytes(log.outputBytes());
        entity.setTruncated(log.truncated());
        entity.setDenied(log.denied());
        entity.setDeniedRule(log.deniedRule());
        entity.setExecutedBy(log.executedBy());
        entity.setExecutedAt(log.executedAt());
        return entity;
    }

    /**
     * 实体 → 读模型。
     *
     * @param entity 实体
     * @return 读模型
     */
    private static CommandLogView toView(ServerCommandLogEntity entity) {
        return new CommandLogView(
                entity.getId(), entity.getTenantId(), entity.getServerId(),
                entity.getCommandSha256(), entity.getCommandDigest(),
                entity.getExitCode(), entity.getDurationMs(), entity.getOutputBytes(),
                Boolean.TRUE.equals(entity.getTruncated()),
                Boolean.TRUE.equals(entity.getDenied()),
                entity.getDeniedRule(), entity.getExecutedBy(), entity.getExecutedAt());
    }
}
