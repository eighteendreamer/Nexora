package com.nexora.log.adapter.output.persistence;

import static com.nexora.log.adapter.output.persistence.entity.table.LogSourceEntityTableDef.LOG_SOURCE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.adapter.output.persistence.entity.LogSourceEntity;
import com.nexora.log.adapter.output.persistence.mapper.LogSourceMapper;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.ContainerName;
import com.nexora.log.domain.model.LogPath;
import com.nexora.log.domain.model.LogSource;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.model.UnitName;
import com.nexora.log.domain.repository.LogSourceRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 日志源仓储实现（{@code observability.log_source}）。
 *
 * <h2>⚠️ 唯一约束的翻译在<u>本层</u>（且与预检查<u>并存</u>）</h2>
 * <p>服务层的「先查重名」是<strong>可读的 409</strong>；本层的
 * {@link DuplicateKeyException} 翻译是<strong>竞态的兜底</strong>（两次查重之间的并发插入）——
 * 没有它，竞态会变成 500。
 *
 * <h2>⚠️ 更新用 {@code ignoreNulls = false}</h2>
 * <p>「从 FILE 改成 DOCKER」要把 {@code log_path} 真正清成 NULL（否则被
 * {@code ck_log_source_shape} 拒掉，而错误离原因很远 —— M12 踩过同款）。
 */
@Repository
public class LogSourceRepositoryImpl implements LogSourceRepository {

    private final LogSourceMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 源 Mapper
     */
    public LogSourceRepositoryImpl(LogSourceMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public LogSource insert(LogSource source) {
        LogSourceEntity entity = toEntity(source);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_NAME_DUPLICATE, "同一服务器内已存在同名日志源");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<LogSource> findById(long tenantId, long sourceId) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_ENTITY)
                .where(LOG_SOURCE_ENTITY.ID.eq(sourceId))
                .and(LOG_SOURCE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(LogSourceRepositoryImpl::toDomain);
    }

    @Override
    public java.util.Map<Long, LogSource> findByIds(
            long tenantId, java.util.Collection<Long> sourceIds) {
        if (sourceIds == null || sourceIds.isEmpty()) {
            // ⚠️ 空集合必须在这里拦掉：`IN ()` 是**语法错误**（不是「匹配零行」）。
            return java.util.Map.of();
        }
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_ENTITY)
                .where(LOG_SOURCE_ENTITY.TENANT_ID.eq(tenantId))
                .and(LOG_SOURCE_ENTITY.ID.in(sourceIds.toArray()));
        java.util.Map<Long, LogSource> result = new java.util.LinkedHashMap<>();
        for (LogSourceEntity row : mapper.selectListByQuery(query)) {
            result.put(row.getId(), toDomain(row));
        }
        return result;
    }

    @Override
    public Optional<LogSource> updateWithVersion(LogSource source) {
        if (source.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带源标识（id 不能为空）");
        }
        long expectedVersion = source.version();
        LogSourceEntity entity = toEntity(source);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper query = QueryWrapper.create()
                .where(LOG_SOURCE_ENTITY.ID.eq(source.id()))
                .and(LOG_SOURCE_ENTITY.TENANT_ID.eq(source.tenantId()))
                .and(LOG_SOURCE_ENTITY.VERSION.eq(expectedVersion));
        try {
            int rows = mapper.updateByQuery(entity, false, query);
            return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    LogErrorCode.LOG_SOURCE_NAME_DUPLICATE, "同一服务器内已存在同名日志源");
        }
    }

    @Override
    public List<LogSource> findPage(long tenantId, Long serverId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_ENTITY)
                .where(LOG_SOURCE_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(LOG_SOURCE_ENTITY.ID.asc())
                .limit(offset, limit);
        if (serverId != null) {
            query.and(LOG_SOURCE_ENTITY.SERVER_ID.eq(serverId));
        }
        return mapper.selectListByQuery(query).stream()
                .map(LogSourceRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long count(long tenantId, Long serverId) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_ENTITY)
                .where(LOG_SOURCE_ENTITY.TENANT_ID.eq(tenantId));
        if (serverId != null) {
            query.and(LOG_SOURCE_ENTITY.SERVER_ID.eq(serverId));
        }
        return mapper.selectCountByQuery(query);
    }

    @Override
    public List<LogSource> findAllEnabled() {
        // ⚠️ 跨租户（唯一的调度路径）—— 采集任务用。
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_ENTITY)
                .where(LOG_SOURCE_ENTITY.ENABLED.eq(true))
                .orderBy(LOG_SOURCE_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream()
                .map(LogSourceRepositoryImpl::toDomain)
                .toList();
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static LogSource toDomain(LogSourceEntity entity) {
        return LogSource.restore(
                entity.getId(), entity.getTenantId(), entity.getServerId(), entity.getName(),
                SourceKind.valueOf(entity.getKind()),
                entity.getUnitName() == null ? null : new UnitName(entity.getUnitName()),
                entity.getLogPath() == null ? null : new LogPath(entity.getLogPath()),
                entity.getContainerName() == null ? null : new ContainerName(
                        entity.getContainerName()),
                entity.getIntervalSeconds(), entity.getMultilinePattern(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion(), entity.getCreatedBy(), entity.getCreatedAt(),
                entity.getUpdatedBy(), entity.getUpdatedAt());
    }

    /**
     * 领域 → 实体。
     *
     * @param source 聚合
     * @return 实体
     */
    private static LogSourceEntity toEntity(LogSource source) {
        LogSourceEntity entity = new LogSourceEntity();
        entity.setId(source.id());
        entity.setTenantId(source.tenantId());
        entity.setServerId(source.serverId());
        entity.setName(source.name());
        entity.setKind(source.kind().name());
        entity.setUnitName(source.unitName() == null ? null : source.unitName().value());
        entity.setLogPath(source.logPath() == null ? null : source.logPath().value());
        entity.setContainerName(
                source.containerName() == null ? null : source.containerName().value());
        entity.setIntervalSeconds(source.intervalSeconds());
        entity.setMultilinePattern(source.multilinePattern());
        entity.setEnabled(source.enabled());
        entity.setVersion(source.version());
        entity.setCreatedBy(source.createdBy());
        entity.setCreatedAt(source.createdAt());
        entity.setUpdatedBy(source.updatedBy());
        entity.setUpdatedAt(source.updatedAt());
        return entity;
    }
}
