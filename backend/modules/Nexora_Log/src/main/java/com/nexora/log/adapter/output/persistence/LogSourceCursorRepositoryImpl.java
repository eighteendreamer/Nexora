package com.nexora.log.adapter.output.persistence;

import static com.nexora.log.adapter.output.persistence.entity.table.LogSourceCursorEntityTableDef.LOG_SOURCE_CURSOR_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.log.adapter.output.persistence.entity.LogSourceCursorEntity;
import com.nexora.log.adapter.output.persistence.mapper.LogSourceCursorMapper;
import com.nexora.log.domain.model.SourceCursor;
import com.nexora.log.domain.model.SourceKind;
import com.nexora.log.domain.repository.LogCursorRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 游标仓储实现（{@code observability.log_source_cursor}）。
 *
 * <h2>⚠️ upsert 是「先查后写」+ 竞态兜底</h2>
 * <p>没有 {@code ON CONFLICT}（MyBatis-Flex 不原生支持）——两次写之间理论上可能被
 * 另一轮采集插入（<strong>单实例下不会</strong>，登记：多实例是第二阶段）；
 * 兜底：插入撞唯一键 → 退化成更新。
 */
@Repository
public class LogSourceCursorRepositoryImpl implements LogCursorRepository {

    private final LogSourceCursorMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 游标 Mapper
     */
    public LogSourceCursorRepositoryImpl(LogSourceCursorMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void upsert(SourceCursor cursor) {
        LogSourceCursorEntity entity = toEntity(cursor);
        boolean exists = mapper.selectCountByQuery(QueryWrapper.create()
                .from(LOG_SOURCE_CURSOR_ENTITY)
                .where(LOG_SOURCE_CURSOR_ENTITY.SOURCE_ID.eq(cursor.sourceId()))) > 0;
        if (exists) {
            update(entity);
            return;
        }
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            // 竞态兜底：另一轮刚插入 → 退化为更新。
            update(entity);
        }
    }

    /**
     * 按主键更新（{@code ignoreNulls = false} —— {@code lastSuccessAt}/{@code lastFailureKind}
     * 的 NULL 是真实语义）。
     *
     * @param entity 实体
     */
    private void update(LogSourceCursorEntity entity) {
        QueryWrapper query = QueryWrapper.create()
                .where(LOG_SOURCE_CURSOR_ENTITY.SOURCE_ID.eq(entity.getSourceId()));
        mapper.updateByQuery(entity, false, query);
    }

    @Override
    public Optional<SourceCursor> findBySourceId(long sourceId) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_CURSOR_ENTITY)
                .where(LOG_SOURCE_CURSOR_ENTITY.SOURCE_ID.eq(sourceId));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(LogSourceCursorRepositoryImpl::toDomain);
    }

    @Override
    public Map<Long, SourceCursor> findBySourceIds(Collection<Long> sourceIds) {
        if (sourceIds == null || sourceIds.isEmpty()) {
            // ⚠️ 空集合必须在这里拦掉：`IN ()` 是**语法错误**（不是「匹配零行」）。
            return Map.of();
        }
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_SOURCE_CURSOR_ENTITY)
                .where(LOG_SOURCE_CURSOR_ENTITY.SOURCE_ID.in(sourceIds.toArray()));
        Map<Long, SourceCursor> result = new LinkedHashMap<>();
        for (LogSourceCursorEntity row : mapper.selectListByQuery(query)) {
            result.put(row.getSourceId(), toDomain(row));
        }
        return result;
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 游标
     */
    private static SourceCursor toDomain(LogSourceCursorEntity entity) {
        return new SourceCursor(
                entity.getSourceId(), entity.getTenantId(), entity.getServerId(),
                SourceKind.valueOf(entity.getKind()), entity.getCursor(),
                entity.getLastSuccessAt(), entity.getConsecutiveFailures(),
                entity.getLastFailureKind(), entity.getUpdatedAt());
    }

    /**
     * 领域 → 实体。
     *
     * @param cursor 游标
     * @return 实体
     */
    private static LogSourceCursorEntity toEntity(SourceCursor cursor) {
        LogSourceCursorEntity entity = new LogSourceCursorEntity();
        entity.setSourceId(cursor.sourceId());
        entity.setTenantId(cursor.tenantId());
        entity.setServerId(cursor.serverId());
        entity.setKind(cursor.kind().name());
        entity.setCursor(cursor.cursor());
        entity.setLastSuccessAt(cursor.lastSuccessAt());
        entity.setConsecutiveFailures(cursor.consecutiveFailures());
        entity.setLastFailureKind(cursor.lastFailureKind());
        entity.setUpdatedAt(cursor.updatedAt());
        return entity;
    }
}
