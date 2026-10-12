package com.nexora.database.adapter.output.persistence;

import static com.nexora.database.adapter.output.persistence.entity.table.DatabaseConnectionEntityTableDef.DATABASE_CONNECTION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.database.adapter.output.persistence.entity.DatabaseConnectionEntity;
import com.nexora.database.adapter.output.persistence.mapper.DatabaseConnectionMapper;
import com.nexora.database.domain.DatabaseErrorCode;
import com.nexora.database.domain.model.ConnectionName;
import com.nexora.database.domain.model.ConnectionParams;
import com.nexora.database.domain.model.ConnectionStatus;
import com.nexora.database.domain.model.DatabaseConnection;
import com.nexora.database.domain.model.DatabaseKind;
import com.nexora.database.domain.model.DatabaseName;
import com.nexora.database.domain.model.HostName;
import com.nexora.database.domain.model.PortNumber;
import com.nexora.database.domain.repository.DatabaseConnectionRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 数据库连接仓储实现（{@code infra.database_connection}）。
 *
 * <h2>⚠️ 四条与全平台同源的纪律</h2>
 * <ol>
 *   <li><strong>唯一约束的翻译在本层</strong>（且与服务层的预检查并存）：
 *       服务层的「先查重名」是**可读的 409**；这里的 {@link DuplicateKeyException}
 *       翻译是**竞态的兜底**（两次查重之间的并发插入）——没有它，竞态会变成 500；</li>
 *   <li><strong>版本递增只在这一处</strong>（新版本 = 期望版本 + 1 —— M08 的 O-36 教训）；</li>
 *   <li><strong>{@code updateByQuery} 传 {@code ignoreNulls = false}</strong> ——
 *       「清空默认库 / 解绑服务器」要把列真正写成 NULL（否则被静默忽略）；</li>
 *   <li>所有查询都带 {@code tenantId} + {@code deleted_at IS NULL}（软删行一律不可见）。</li>
 * </ol>
 */
@Repository
public class DatabaseConnectionRepositoryImpl implements DatabaseConnectionRepository {

    private final DatabaseConnectionMapper mapper;

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param mapper     连接 Mapper
     * @param jsonMapper JSON 映射器（params 的 jsonb 往返）
     */
    public DatabaseConnectionRepositoryImpl(DatabaseConnectionMapper mapper, JsonMapper jsonMapper) {
        this.mapper = mapper;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public DatabaseConnection insert(DatabaseConnection connection) {
        DatabaseConnectionEntity entity = toEntity(connection);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    DatabaseErrorCode.DATABASE_CONNECTION_NAME_DUPLICATE, "已存在同名数据库连接");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<DatabaseConnection> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_CONNECTION_ENTITY)
                .where(DATABASE_CONNECTION_ENTITY.ID.eq(id))
                .and(DATABASE_CONNECTION_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CONNECTION_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<DatabaseConnection> findByName(long tenantId, ConnectionName name) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_CONNECTION_ENTITY)
                .where(DATABASE_CONNECTION_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CONNECTION_ENTITY.NAME.eq(name.value()))
                .and(DATABASE_CONNECTION_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<DatabaseConnection> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_CONNECTION_ENTITY)
                .where(DATABASE_CONNECTION_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CONNECTION_ENTITY.DELETED_AT.isNull())
                .orderBy(DATABASE_CONNECTION_ENTITY.ID.asc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_CONNECTION_ENTITY)
                .where(DATABASE_CONNECTION_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CONNECTION_ENTITY.DELETED_AT.isNull());
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<DatabaseConnection> updateWithVersion(DatabaseConnection connection) {
        if (connection.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带连接标识（id 不能为空）");
        }
        long expectedVersion = connection.version();
        DatabaseConnectionEntity entity = toEntity(connection);
        // ⚠️ 版本递增**只在这一处**（新版本 = 期望版本 + 1）
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DATABASE_CONNECTION_ENTITY.ID.eq(connection.id()))
                .and(DATABASE_CONNECTION_ENTITY.TENANT_ID.eq(connection.tenantId()))
                .and(DATABASE_CONNECTION_ENTITY.VERSION.eq(expectedVersion));
        // ignoreNulls = false：清空默认库 / 解绑服务器要把列真正写成 NULL
        int rows = mapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean softDelete(
            long tenantId, long id, long expectedVersion, Instant at, String operator) {
        Instant deletedAt = at == null ? Instant.now() : at;
        DatabaseConnectionEntity patch = new DatabaseConnectionEntity();
        patch.setDeletedAt(deletedAt);
        patch.setUpdatedAt(deletedAt);
        patch.setUpdatedBy(operator);
        patch.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DATABASE_CONNECTION_ENTITY.ID.eq(id))
                .and(DATABASE_CONNECTION_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CONNECTION_ENTITY.VERSION.eq(expectedVersion))
                .and(DATABASE_CONNECTION_ENTITY.DELETED_AT.isNull());
        return mapper.updateByQuery(patch, false, wrapper) > 0;
    }

    // ────────────────────────── 映射 ──────────────────────────

    /** 领域 → 实体。 */
    private DatabaseConnectionEntity toEntity(DatabaseConnection connection) {
        DatabaseConnectionEntity entity = new DatabaseConnectionEntity();
        entity.setId(connection.id());
        entity.setTenantId(connection.tenantId());
        entity.setName(connection.name().value());
        entity.setKind(connection.kind().name());
        entity.setHost(connection.host().value());
        entity.setPort(connection.port().value());
        entity.setDatabaseName(
                connection.databaseName() == null ? null : connection.databaseName().value());
        entity.setParams(serializeParams(connection.params()));
        entity.setServerId(connection.serverId());
        entity.setCredentialId(connection.credentialId());
        entity.setStatus(connection.status().name());
        entity.setVersion(connection.version());
        entity.setCreatedBy(connection.createdBy());
        entity.setCreatedAt(connection.createdAt());
        entity.setUpdatedBy(connection.updatedBy());
        entity.setUpdatedAt(connection.updatedAt());
        entity.setDeletedAt(connection.deletedAt());
        return entity;
    }

    /** 实体 → 领域。 */
    private DatabaseConnection toDomain(DatabaseConnectionEntity entity) {
        return DatabaseConnection.restore(
                entity.getId(),
                entity.getTenantId(),
                new ConnectionName(entity.getName()),
                DatabaseKind.valueOf(entity.getKind()),
                new HostName(entity.getHost()),
                new PortNumber(entity.getPort()),
                entity.getDatabaseName() == null ? null : new DatabaseName(entity.getDatabaseName()),
                deserializeParams(entity.getParams()),
                entity.getServerId(),
                entity.getCredentialId(),
                ConnectionStatus.valueOf(entity.getStatus()),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getDeletedAt());
    }

    /** params 反序列化（库层 CHECK 保证是 JSON 对象；损坏不降级——直说）。 */
    private ConnectionParams deserializeParams(String raw) {
        if (raw == null || raw.isBlank()) {
            return ConnectionParams.empty();
        }
        try {
            Map<String, String> values =
                    jsonMapper.readValue(raw, new TypeReference<Map<String, String>>() {});
            return new ConnectionParams(values);
        } catch (JacksonException e) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, "连接参数读取失败（数据异常）");
        }
    }

    /** params 序列化。 */
    private String serializeParams(ConnectionParams params) {
        try {
            return jsonMapper.writeValueAsString(params.values());
        } catch (JacksonException e) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, "连接参数序列化失败");
        }
    }
}
