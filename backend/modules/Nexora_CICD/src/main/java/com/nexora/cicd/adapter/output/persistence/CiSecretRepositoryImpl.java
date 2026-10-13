package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiSecretEntityTableDef.CI_SECRET_ENTITY;

import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiSecretEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiSecretMapper;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiSecret;
import com.nexora.cicd.domain.model.SecretKey;
import com.nexora.cicd.domain.repository.CiSecretRepository;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 秘密仓储实现（{@code devops.ci_secret}）。
 *
 * <p>⚠️ 本类接触的**永远是密文**（{@code encryptedValue}）——明文不出现在任何签名里
 * （类型事实，不是纪律——见 {@code CiSecret} 的类注释）。
 */
@Repository
public class CiSecretRepositoryImpl implements CiSecretRepository {

    private final CiSecretMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 秘密 Mapper
     */
    public CiSecretRepositoryImpl(CiSecretMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public CiSecret insert(CiSecret secret) {
        CiSecretEntity entity = toEntity(secret);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    CiErrorCode.CI_SECRET_KEY_CONFLICT, "同名键已存在（同一作用域内）");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<CiSecret> findByKey(long tenantId, Long pipelineId, SecretKey key) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_SECRET_ENTITY)
                .where(CI_SECRET_ENTITY.TENANT_ID.eq(tenantId))
                .and(scopeEquals(pipelineId))
                .and(CI_SECRET_ENTITY.SECRET_KEY.eq(key.value()));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<CiSecret> findPage(long tenantId, Long pipelineId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_SECRET_ENTITY)
                .where(CI_SECRET_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId != null) {
            query = query.and(CI_SECRET_ENTITY.PIPELINE_ID.eq(pipelineId));
        }
        query = query.orderBy(CI_SECRET_ENTITY.ID.asc()).limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, Long pipelineId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_SECRET_ENTITY)
                .where(CI_SECRET_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId != null) {
            query = query.and(CI_SECRET_ENTITY.PIPELINE_ID.eq(pipelineId));
        }
        return mapper.selectCountByQuery(query);
    }

    @Override
    public List<CiSecret> findForScope(long tenantId, Long pipelineId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_SECRET_ENTITY)
                .where(CI_SECRET_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId == null) {
            query = query.and(CI_SECRET_ENTITY.PIPELINE_ID.isNull());
        } else {
            query = query.and(
                    CI_SECRET_ENTITY.PIPELINE_ID.isNull()
                            .or(CI_SECRET_ENTITY.PIPELINE_ID.eq(pipelineId)));
        }
        query = query.orderBy(CI_SECRET_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<CiSecret> updateWithVersion(CiSecret secret) {
        if (secret.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带秘密标识（id 不能为空）");
        }
        long expectedVersion = secret.version();
        CiSecretEntity entity = toEntity(secret);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_SECRET_ENTITY.ID.eq(secret.id()))
                .and(CI_SECRET_ENTITY.TENANT_ID.eq(secret.tenantId()))
                .and(CI_SECRET_ENTITY.VERSION.eq(expectedVersion));
        int rows = mapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean delete(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .where(CI_SECRET_ENTITY.ID.eq(id))
                .and(CI_SECRET_ENTITY.TENANT_ID.eq(tenantId));
        return mapper.deleteByQuery(query) > 0;
    }

    // ────────────────────────── 映射 ──────────────────────────

    private static QueryCondition scopeEquals(Long pipelineId) {
        return pipelineId == null
                ? CI_SECRET_ENTITY.PIPELINE_ID.isNull()
                : CI_SECRET_ENTITY.PIPELINE_ID.eq(pipelineId);
    }

    private CiSecretEntity toEntity(CiSecret secret) {
        CiSecretEntity entity = new CiSecretEntity();
        entity.setId(secret.id());
        entity.setTenantId(secret.tenantId());
        entity.setPipelineId(secret.pipelineId());
        entity.setSecretKey(secret.key().value());
        entity.setEncryptedValue(secret.encryptedValue());
        entity.setKeyVersion(secret.keyVersion());
        entity.setRotationNo(secret.rotationNo());
        entity.setVersion(secret.version());
        entity.setCreatedBy(secret.createdBy());
        entity.setCreatedAt(secret.createdAt());
        entity.setUpdatedBy(secret.updatedBy());
        entity.setUpdatedAt(secret.updatedAt());
        return entity;
    }

    private CiSecret toDomain(CiSecretEntity entity) {
        return CiSecret.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getPipelineId(),
                new SecretKey(entity.getSecretKey()),
                entity.getEncryptedValue(),
                entity.getKeyVersion(),
                entity.getRotationNo(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
