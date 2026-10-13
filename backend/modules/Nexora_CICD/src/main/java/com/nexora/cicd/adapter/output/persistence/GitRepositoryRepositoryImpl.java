package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiRepositoryEntityTableDef.CI_REPOSITORY_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRepositoryEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiRepositoryMapper;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.BranchName;
import com.nexora.cicd.domain.model.GitProviderKind;
import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.RepositoryName;
import com.nexora.cicd.domain.model.RepoUrl;
import com.nexora.cicd.domain.repository.GitRepositoryRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 仓库仓储实现（{@code devops.ci_repository}）。
 *
 * <h2>⚠️ 四条与全平台同源的纪律（照 M17）</h2>
 * <ol>
 *   <li>唯一约束的翻译在本层（服务层预检查 + 这里竞态兜底）；</li>
 *   <li><strong>版本递增只在这一处</strong>；</li>
 *   <li>{@code updateByQuery} 的 {@code ignoreNulls}：整体替换用 {@code false}、
 *       部分 patch（软删）用 {@code true}（写反的后果 M17 逐字记录过）；</li>
 *   <li>按租户的查询都带 {@code tenant_id} + {@code deleted_at IS NULL}。</li>
 * </ol>
 * ⚠️ {@link #findByTokenHash} 是刻意的**无租户**查询（webhook 入口——见接口注释）。
 */
@Repository
public class GitRepositoryRepositoryImpl implements GitRepositoryRepository {

    private final CiRepositoryMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 仓库 Mapper
     */
    public GitRepositoryRepositoryImpl(CiRepositoryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public GitRepository insert(GitRepository repository) {
        CiRepositoryEntity entity = toEntity(repository);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            // 名字重复（软删后释放——部分唯一索引）是唯一现实可撞的约束；
            // token 是 128 位随机值，撞哈希的概率可忽略。
            throw new NexoraException(
                    CiErrorCode.CI_REPOSITORY_NAME_DUPLICATE, "已存在同名仓库");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<GitRepository> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REPOSITORY_ENTITY)
                .where(CI_REPOSITORY_ENTITY.ID.eq(id))
                .and(CI_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<GitRepository> findByName(long tenantId, RepositoryName name) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REPOSITORY_ENTITY)
                .where(CI_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REPOSITORY_ENTITY.NAME.eq(name.value()))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<GitRepository> findByTokenHash(String tokenHash) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REPOSITORY_ENTITY)
                .where(CI_REPOSITORY_ENTITY.WEBHOOK_TOKEN_HASH.eq(tokenHash))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<GitRepository> findByIds(long tenantId, java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REPOSITORY_ENTITY)
                .where(CI_REPOSITORY_ENTITY.ID.in(ids))
                .and(CI_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public List<GitRepository> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REPOSITORY_ENTITY)
                .where(CI_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull())
                .orderBy(CI_REPOSITORY_ENTITY.ID.asc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REPOSITORY_ENTITY)
                .where(CI_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull());
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<GitRepository> updateWithVersion(GitRepository repository) {
        if (repository.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带仓库标识（id 不能为空）");
        }
        long expectedVersion = repository.version();
        CiRepositoryEntity entity = toEntity(repository);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_REPOSITORY_ENTITY.ID.eq(repository.id()))
                .and(CI_REPOSITORY_ENTITY.TENANT_ID.eq(repository.tenantId()))
                .and(CI_REPOSITORY_ENTITY.VERSION.eq(expectedVersion));
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    CiErrorCode.CI_REPOSITORY_NAME_DUPLICATE, "已存在同名仓库");
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean softDelete(
            long tenantId, long id, long expectedVersion, Instant at, String operator) {
        Instant deletedAt = at == null ? Instant.now() : at;
        CiRepositoryEntity patch = new CiRepositoryEntity();
        patch.setDeletedAt(deletedAt);
        patch.setUpdatedAt(deletedAt);
        patch.setUpdatedBy(operator);
        patch.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_REPOSITORY_ENTITY.ID.eq(id))
                .and(CI_REPOSITORY_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REPOSITORY_ENTITY.VERSION.eq(expectedVersion))
                .and(CI_REPOSITORY_ENTITY.DELETED_AT.isNull());
        // ⚠️ ignoreNulls = true：这是**部分实体**（只设 4 个字段）——传 false 会把
        //    name / repo_url / tenant_id 等全写成 NULL（M17 的真实事故形态）。
        return mapper.updateByQuery(patch, true, wrapper) > 0;
    }

    // ────────────────────────── 映射 ──────────────────────────

    private CiRepositoryEntity toEntity(GitRepository repository) {
        CiRepositoryEntity entity = new CiRepositoryEntity();
        entity.setId(repository.id());
        entity.setTenantId(repository.tenantId());
        entity.setName(repository.name().value());
        entity.setProviderKind(repository.providerKind().name());
        entity.setRepoUrl(repository.repoUrl().value());
        entity.setDefaultBranch(repository.defaultBranch().value());
        entity.setWebhookTokenHash(repository.webhookTokenHash());
        entity.setCheckoutSecretKey(repository.checkoutSecretKey());
        entity.setEnabled(repository.enabled());
        entity.setVersion(repository.version());
        entity.setCreatedBy(repository.createdBy());
        entity.setCreatedAt(repository.createdAt());
        entity.setUpdatedBy(repository.updatedBy());
        entity.setUpdatedAt(repository.updatedAt());
        entity.setDeletedAt(repository.deletedAt());
        return entity;
    }

    private GitRepository toDomain(CiRepositoryEntity entity) {
        return GitRepository.restore(
                entity.getId(),
                entity.getTenantId(),
                new RepositoryName(entity.getName()),
                GitProviderKind.valueOf(entity.getProviderKind()),
                new RepoUrl(entity.getRepoUrl()),
                new BranchName(entity.getDefaultBranch()),
                entity.getWebhookTokenHash(),
                entity.getCheckoutSecretKey(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getDeletedAt());
    }
}
