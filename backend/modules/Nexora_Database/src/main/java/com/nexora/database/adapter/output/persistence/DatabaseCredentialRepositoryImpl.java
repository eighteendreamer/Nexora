package com.nexora.database.adapter.output.persistence;

import static com.nexora.database.adapter.output.persistence.entity.table.DatabaseCredentialEntityTableDef.DATABASE_CREDENTIAL_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.database.adapter.output.persistence.entity.DatabaseCredentialEntity;
import com.nexora.database.adapter.output.persistence.mapper.DatabaseCredentialMapper;
import com.nexora.database.domain.model.CredentialUsername;
import com.nexora.database.domain.model.DatabaseCredential;
import com.nexora.database.domain.repository.DatabaseCredentialRepository;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 数据库凭据仓储实现（{@code infra.database_credential}）。
 *
 * <p>⚠️ {@code updateWithVersion} 传 {@code ignoreNulls = false} —— 与全平台同款
 * （本表暂无「必须写 NULL」的列，但保持同一纪律，将来加列不会踩坑）。
 */
@Repository
public class DatabaseCredentialRepositoryImpl implements DatabaseCredentialRepository {

    private final DatabaseCredentialMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 凭据 Mapper
     */
    public DatabaseCredentialRepositoryImpl(DatabaseCredentialMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public DatabaseCredential insert(DatabaseCredential credential) {
        DatabaseCredentialEntity entity = toEntity(credential);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<DatabaseCredential> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_CREDENTIAL_ENTITY)
                .where(DATABASE_CREDENTIAL_ENTITY.ID.eq(id))
                .and(DATABASE_CREDENTIAL_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CREDENTIAL_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<DatabaseCredential> findByConnectionId(long tenantId, long connectionId) {
        // ⚠️ 执行查询的热路径（唯一索引即点查——uk_database_credential_connection）
        QueryWrapper query = QueryWrapper.create()
                .from(DATABASE_CREDENTIAL_ENTITY)
                .where(DATABASE_CREDENTIAL_ENTITY.TENANT_ID.eq(tenantId))
                .and(DATABASE_CREDENTIAL_ENTITY.CONNECTION_ID.eq(connectionId))
                .and(DATABASE_CREDENTIAL_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<DatabaseCredential> updateWithVersion(DatabaseCredential credential) {
        if (credential.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带凭据标识（id 不能为空）");
        }
        long expectedVersion = credential.version();
        DatabaseCredentialEntity entity = toEntity(credential);
        // ⚠️ 版本递增**只在这一处**
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DATABASE_CREDENTIAL_ENTITY.ID.eq(credential.id()))
                .and(DATABASE_CREDENTIAL_ENTITY.TENANT_ID.eq(credential.tenantId()))
                .and(DATABASE_CREDENTIAL_ENTITY.VERSION.eq(expectedVersion));
        int rows = mapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    // ────────────────────────── 映射 ──────────────────────────

    private DatabaseCredentialEntity toEntity(DatabaseCredential credential) {
        DatabaseCredentialEntity entity = new DatabaseCredentialEntity();
        entity.setId(credential.id());
        entity.setTenantId(credential.tenantId());
        entity.setConnectionId(credential.connectionId());
        entity.setUsername(credential.username().value());
        entity.setEncryptedSecret(credential.encryptedSecret());
        entity.setKeyVersion(credential.keyVersion());
        entity.setRotationNo(credential.rotationNo());
        entity.setVersion(credential.version());
        entity.setCreatedBy(credential.createdBy());
        entity.setCreatedAt(credential.createdAt());
        entity.setUpdatedBy(credential.updatedBy());
        entity.setUpdatedAt(credential.updatedAt());
        entity.setDeletedAt(credential.deletedAt());
        return entity;
    }

    private DatabaseCredential toDomain(DatabaseCredentialEntity entity) {
        return DatabaseCredential.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getConnectionId(),
                new CredentialUsername(entity.getUsername()),
                entity.getEncryptedSecret(),
                entity.getKeyVersion(),
                entity.getRotationNo(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getDeletedAt());
    }
}
