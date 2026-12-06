package com.nexora.artifact.adapter.output.persistence;

import static com.nexora.artifact.adapter.output.persistence.entity.table.ArtifactRepositoryEntityTableDef.ARTIFACT_REPOSITORY_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.artifact.adapter.output.persistence.entity.ArtifactRepositoryEntity;
import com.nexora.artifact.adapter.output.persistence.mapper.ArtifactRepositoryMapper;
import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactRepository;
import com.nexora.artifact.domain.repository.ArtifactRepositoryStore;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 制品仓库仓储实现（{@code devops.artifact_repository}）。
 *
 * <h2>⚠️ 重名只有一处翻译</h2>
 * <p>{@code DuplicateKeyException} → 409 {@code ARTIFACT_REPOSITORY_NAME_DUPLICATE}。
 * 不在服务层「先查再插」：那是<b>两个事务之间的竞态</b>，库层唯一索引才是真正的闸门
 * （与 M15 的 {@code DeployEnvironmentRepositoryImpl} 同一取舍）。
 */
@Repository
public class ArtifactRepositoryStoreImpl implements ArtifactRepositoryStore {

    private final ArtifactRepositoryMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 仓库 Mapper
     */
    public ArtifactRepositoryStoreImpl(ArtifactRepositoryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public ArtifactRepository insert(ArtifactRepository repository) {
        ArtifactRepositoryEntity entity = toEntity(repository);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_REPOSITORY_NAME_DUPLICATE,
                    "已存在同名制品仓库：" + repository.name().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<ArtifactRepository> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_REPOSITORY_ENTITY)
                .where(ARTIFACT_REPOSITORY_ENTITY.ID.eq(id))
                .and(ARTIFACT_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<ArtifactRepository> findByName(long tenantId, String name) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_REPOSITORY_ENTITY)
                .where(ARTIFACT_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(ARTIFACT_REPOSITORY_ENTITY.NAME.eq(name));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<ArtifactRepository> findAll(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_REPOSITORY_ENTITY)
                .where(ARTIFACT_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(ARTIFACT_REPOSITORY_ENTITY.NAME.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<ArtifactRepository> updateWithVersion(ArtifactRepository repository) {
        if (repository.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带仓库标识（id 不能为空）");
        }
        long expectedVersion = repository.version();
        ArtifactRepositoryEntity entity = toEntity(repository);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(ARTIFACT_REPOSITORY_ENTITY.ID.eq(repository.id()))
                .and(ARTIFACT_REPOSITORY_ENTITY.TENANT_ID.eq(repository.tenantId()))
                .and(ARTIFACT_REPOSITORY_ENTITY.VERSION.eq(expectedVersion));
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_REPOSITORY_NAME_DUPLICATE,
                    "已存在同名制品仓库：" + repository.name().value());
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    // ────────────────────────── 映射 ──────────────────────────

    private ArtifactRepositoryEntity toEntity(ArtifactRepository repository) {
        ArtifactRepositoryEntity entity = new ArtifactRepositoryEntity();
        entity.setId(repository.id());
        entity.setTenantId(repository.tenantId());
        entity.setProjectId(repository.projectId());
        entity.setName(repository.name().value());
        entity.setKind(repository.kind().name());
        entity.setRetentionDays(repository.retentionDays());
        entity.setDescription(repository.description());
        entity.setEnabled(repository.enabled());
        entity.setVersion(repository.version());
        entity.setCreatedAt(repository.createdAt());
        entity.setUpdatedAt(repository.updatedAt());
        return entity;
    }

    private ArtifactRepository toDomain(ArtifactRepositoryEntity entity) {
        return ArtifactRepository.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getProjectId(),
                entity.getName(),
                ArtifactKind.valueOf(entity.getKind()),
                entity.getRetentionDays() == null ? 0 : entity.getRetentionDays(),
                entity.getDescription(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
