package com.nexora.database.adapter.output.persistence;

import static com.nexora.database.adapter.output.persistence.entity.table.DatabaseQueryHistoryEntityTableDef.DATABASE_QUERY_HISTORY_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.database.adapter.output.persistence.entity.DatabaseQueryHistoryEntity;
import com.nexora.database.adapter.output.persistence.mapper.DatabaseQueryHistoryMapper;
import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryHistoryStatus;
import com.nexora.database.domain.model.SqlText;
import com.nexora.database.domain.repository.QueryHistoryRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 查询历史仓储实现（{@code infra.database_query_history}，**append-only**）。
 *
 * <p>⚠️ 本实现**没有 update 方法**（接口里就没有——{@code 09} 有架构断言）。
 * 唯一删除路径是 {@link #deleteBefore}（Housekeeping 的保留期时间界）。
 *
 * <p>⚠️ 时间界一律用 {@link Instant} 入参并交给驱动绑定 {@code timestamptz} ——
 * **不做** SQL 里的 {@code extract(...)} 运算（会话时区坑，{@code MEMORY.md} 3.1⑧）。
 */
@Repository
public class DatabaseQueryHistoryRepositoryImpl implements QueryHistoryRepository {

    private final DatabaseQueryHistoryMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 历史 Mapper
     */
    public DatabaseQueryHistoryRepositoryImpl(DatabaseQueryHistoryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public QueryHistoryEntry append(QueryHistoryEntry entry) {
        DatabaseQueryHistoryEntity entity = toEntity(entry);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public List<QueryHistoryEntry> findPage(
            long tenantId,
            Long connectionId,
            QueryHistoryStatus status,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_QUERY_HISTORY_ENTITY)
                .where(DATABASE_QUERY_HISTORY_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(DATABASE_QUERY_HISTORY_ENTITY.CREATED_AT.desc())
                .orderBy(DATABASE_QUERY_HISTORY_ENTITY.ID.desc())
                .limit(offset, limit);
        applyFilters(query, connectionId, status, from, to);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(
            long tenantId, Long connectionId, QueryHistoryStatus status, Instant from, Instant to) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_QUERY_HISTORY_ENTITY)
                .where(DATABASE_QUERY_HISTORY_ENTITY.TENANT_ID.eq(tenantId));
        applyFilters(query, connectionId, status, from, to);
        return mapper.selectCountByQuery(query);
    }

    @Override
    public int deleteBefore(long tenantId, Instant cutoff) {
        // 「严格小于」——恰好等于 cutoff 的行不算过期（时间界用例钉住这一约定）
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_QUERY_HISTORY_ENTITY)
                .where(DATABASE_QUERY_HISTORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_QUERY_HISTORY_ENTITY.CREATED_AT.lt(cutoff));
        return mapper.deleteByQuery(query);
    }

    @Override
    public List<Long> findDistinctTenantIds() {
        // Housekeeping 专用：按租户套用各自的保留期（不能用平台默认一刀切）
        List<DatabaseQueryHistoryEntity> rows = mapper.selectListByQuery(
                QueryWrapper.create()
                        .select(DATABASE_QUERY_HISTORY_ENTITY.TENANT_ID)
                        .from(DATABASE_QUERY_HISTORY_ENTITY)
                        .groupBy(DATABASE_QUERY_HISTORY_ENTITY.TENANT_ID));
        return rows.stream().map(DatabaseQueryHistoryEntity::getTenantId).distinct().toList();
    }

    /** 过滤条件全可空（不过滤就不进 WHERE——保持查询形状与计数口径一致）。 */
    private static void applyFilters(
            QueryWrapper query,
            Long connectionId,
            QueryHistoryStatus status,
            Instant from,
            Instant to) {
        if (connectionId != null) {
            query.and(DATABASE_QUERY_HISTORY_ENTITY.CONNECTION_ID.eq(connectionId));
        }
        if (status != null) {
            query.and(DATABASE_QUERY_HISTORY_ENTITY.STATUS.eq(status.name()));
        }
        if (from != null) {
            query.and(DATABASE_QUERY_HISTORY_ENTITY.CREATED_AT.ge(from));
        }
        if (to != null) {
            query.and(DATABASE_QUERY_HISTORY_ENTITY.CREATED_AT.le(to));
        }
    }

    // ────────────────────────── 映射 ──────────────────────────

    private DatabaseQueryHistoryEntity toEntity(QueryHistoryEntry entry) {
        DatabaseQueryHistoryEntity entity = new DatabaseQueryHistoryEntity();
        entity.setId(entry.id());
        entity.setTenantId(entry.tenantId());
        entity.setConnectionId(entry.connectionId());
        entity.setConnectionName(entry.connectionNameSnapshot());
        entity.setUserId(entry.userId());
        entity.setUsername(entry.usernameSnapshot());
        entity.setDatabaseName(entry.databaseNameSnapshot());
        entity.setSqlText(entry.sqlText().value());
        entity.setStatus(entry.status().name());
        entity.setViolationRule(entry.violationRule());
        entity.setRowCount(entry.rowCount());
        entity.setElapsedMillis(entry.elapsedMillis());
        entity.setCreatedAt(entry.createdAt());
        return entity;
    }

    private QueryHistoryEntry toDomain(DatabaseQueryHistoryEntity entity) {
        return QueryHistoryEntry.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getConnectionId(),
                entity.getConnectionName(),
                entity.getUserId(),
                entity.getUsername(),
                entity.getDatabaseName(),
                entity.getSqlText(),
                entity.getStatus(),
                entity.getViolationRule(),
                entity.getRowCount(),
                entity.getElapsedMillis(),
                entity.getCreatedAt());
    }
}
