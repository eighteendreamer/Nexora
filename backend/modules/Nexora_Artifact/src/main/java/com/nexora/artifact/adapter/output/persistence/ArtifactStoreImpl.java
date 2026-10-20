package com.nexora.artifact.adapter.output.persistence;

import static com.nexora.artifact.adapter.output.persistence.entity.table.ArtifactEntityTableDef.ARTIFACT_ENTITY;

import com.mybatisflex.core.query.QueryCondition;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.artifact.adapter.output.persistence.entity.ArtifactEntity;
import com.nexora.artifact.adapter.output.persistence.mapper.ArtifactMapper;
import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.artifact.domain.model.Artifact;
import com.nexora.artifact.domain.model.ArtifactKind;
import com.nexora.artifact.domain.model.ArtifactStatus;
import com.nexora.artifact.domain.model.OciCoordinate;
import com.nexora.artifact.domain.repository.ArtifactStore;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.common.pagination.PageSlice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 制品仓储实现（{@code devops.artifact}）。
 *
 * <h2>⚠️⚠️ 过期过滤是「按仓库的 OR 条件」，不是 SQL 里的 JOIN</h2>
 * <p>过期 = {@code created_at < 截止时刻}，而截止时刻来自<b>另一个聚合</b>的保留期。
 * 本层不 JOIN {@code artifact_repository}（那会让「过期口径」出现第二个实现），
 * 而是把调用方算好的 {@link ExpiryWindow} 展开成
 * {@code (repository_id = X AND created_at < cutoffX) OR …}。
 *
 * <p>⚠️ 这里有一个<b>必须由调用方保证</b>的前提：{@code windows} 覆盖该租户的<b>全部</b>仓库。
 * 漏掉一个仓库，{@code expired=false} 的过滤会把它下面的制品全部排除
 * （因为「没有任何一个窗口匹配」）—— 这正是 {@code ArtifactQueryService} 里
 * 「窗口由 {@code findAll} 生成」而不是「由过滤条件里的 repositoryId 生成」的原因。
 *
 * <h2>⚠️ 软删用条件更新（不是乐观锁）</h2>
 * <p>本表没有 {@code version} 列（{@code 02} §3.1）：{@code WHERE status='AVAILABLE'}
 * 命中 0 行 = 已被别人删掉 —— 调用方据此返回 409（不是 404）。
 */
@Repository
public class ArtifactStoreImpl implements ArtifactStore {

    /** 软删 / 状态列的枚举值（与库层 CHECK 同源）。 */
    private static final String STATUS_DELETED = "DELETED";

    private final ArtifactMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 制品 Mapper
     */
    public ArtifactStoreImpl(ArtifactMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Artifact insert(Artifact artifact) {
        ArtifactEntity entity = toEntity(artifact);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_VERSION_EXISTS,
                    "该仓库里已存在版本 " + artifact.version().value() + "（版本不可覆盖 —— 请发新版本）");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Artifact> findActiveById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_ENTITY)
                .where(ARTIFACT_ENTITY.ID.eq(id))
                .and(ARTIFACT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ARTIFACT_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public PageSlice<Artifact> search(
            long tenantId,
            ArtifactFilter filter,
            List<ExpiryWindow> windows,
            int offset,
            int limit) {
        QueryWrapper query = baseQuery(tenantId, filter, windows);
        long total = mapper.selectCountByQuery(query);
        int safeLimit = Math.max(1, limit);
        int pageNumber = (Math.max(0, offset) / safeLimit) + 1;
        if (total == 0) {
            return PageSlice.empty(pageNumber, safeLimit);
        }
        query.orderBy(ARTIFACT_ENTITY.CREATED_AT.desc()).orderBy(ARTIFACT_ENTITY.ID.desc())
                .limit(Math.max(0, offset), safeLimit);
        List<Artifact> items = mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
        return new PageSlice<>(items, total, pageNumber, safeLimit);
    }

    @Override
    public long countActive(long tenantId, long repositoryId) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_ENTITY)
                .where(ARTIFACT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ARTIFACT_ENTITY.REPOSITORY_ID.eq(repositoryId))
                .and(ARTIFACT_ENTITY.DELETED_AT.isNull());
        return mapper.selectCountByQuery(query);
    }

    @Override
    public long countExpired(long tenantId, long repositoryId, Instant expiredBefore) {
        if (expiredBefore == null) {
            // 该仓库永久保留 —— 恒为 0（⚠️ 不是「查一次得到 0」，而是「构造上不可能有过期」）
            return 0L;
        }
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_ENTITY)
                .where(ARTIFACT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ARTIFACT_ENTITY.REPOSITORY_ID.eq(repositoryId))
                .and(ARTIFACT_ENTITY.DELETED_AT.isNull())
                .and(ARTIFACT_ENTITY.CREATED_AT.lt(expiredBefore));
        return mapper.selectCountByQuery(query);
    }

    @Override
    public List<Artifact> findExpired(
            long tenantId, Long repositoryId, List<ExpiryWindow> windows, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_ENTITY)
                .where(ARTIFACT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ARTIFACT_ENTITY.DELETED_AT.isNull());
        if (repositoryId != null) {
            query.and(ARTIFACT_ENTITY.REPOSITORY_ID.eq(repositoryId));
        }
        List<ExpiryWindow> scoped = repositoryId == null
                ? windows
                : windows.stream().filter(window -> window.repositoryId() == repositoryId).toList();
        query.and(expiredCondition(scoped, true));
        query.orderBy(ARTIFACT_ENTITY.CREATED_AT.asc())
                .limit(Math.max(1, limit));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public boolean markDeleted(long tenantId, long id, Instant now) {
        ArtifactEntity patch = new ArtifactEntity();
        patch.setStatus(STATUS_DELETED);
        patch.setDeletedAt(now);
        patch.setUpdatedAt(now);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(ARTIFACT_ENTITY.ID.eq(id))
                .and(ARTIFACT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ARTIFACT_ENTITY.STATUS.eq(ArtifactStatus.AVAILABLE.name()));
        // ⚠️ ignoreNulls = true：这是**部分更新**（只写三列）。
        //    传 false 会把 patch 里没赋值的列一起 SET 成 NULL —— 一次软删清空整行。
        return mapper.updateByQuery(patch, true, wrapper) == 1;
    }

    // ────────────────────────── 条件构造 ──────────────────────────

    private QueryWrapper baseQuery(long tenantId, ArtifactFilter filter, List<ExpiryWindow> windows) {
        QueryWrapper query = QueryWrapper.create()
                .from(ARTIFACT_ENTITY)
                .where(ARTIFACT_ENTITY.TENANT_ID.eq(tenantId));
        if (filter.repositoryId() != null) {
            query.and(ARTIFACT_ENTITY.REPOSITORY_ID.eq(filter.repositoryId()));
        }
        if (filter.kind() != null) {
            query.and(ARTIFACT_ENTITY.KIND.eq(filter.kind().name()));
        }
        if (filter.status() != null) {
            query.and(ARTIFACT_ENTITY.STATUS.eq(filter.status().name()));
        }
        if (filter.sourceRunId() != null) {
            query.and(ARTIFACT_ENTITY.SOURCE_RUN_ID.eq(filter.sourceRunId()));
        }
        if (filter.keyword() != null && !filter.keyword().isBlank()) {
            // ⚠️ 版本号的大小写是**有意义的**（`1.2.3-BETA` 与 `1.2.3-beta` 是两个版本），
            //    但「搜 1.2.3-beta 找不到 BETA」会让用户以为记录不存在 —— 因此用 lower() 两边归一。
            // ⚠️ 只搜 version，**不搜 storageKey**（键里有租户前缀，搜它等于泄漏别人的键形状）。
            String pattern = "%" + filter.keyword().trim().toLowerCase(java.util.Locale.ROOT) + "%";
            query.and(QueryMethods.lower(ARTIFACT_ENTITY.VERSION).like(pattern));
        }
        if (filter.expired() != null) {
            query.and(expiredCondition(windows, filter.expired()));
        }
        return query;
    }

    /**
     * 过期条件。
     *
     * @param windows 过期窗口（<b>必须覆盖该租户全部仓库</b>）
     * @param expired {@code true} = 只要过期的；{@code false} = 只要没过期的
     * @return 条件
     */
    private QueryCondition expiredCondition(List<ExpiryWindow> windows, boolean expired) {
        QueryCondition condition = null;
        for (ExpiryWindow window : windows) {
            QueryCondition term;
            if (expired) {
                // 永久保留的仓库（cutoff 为 null）里没有「过期」这回事
                if (window.cutoff() == null) {
                    continue;
                }
                term = ARTIFACT_ENTITY.REPOSITORY_ID.eq(window.repositoryId())
                        .and(ARTIFACT_ENTITY.CREATED_AT.lt(window.cutoff()));
            } else {
                term = window.cutoff() == null
                        ? ARTIFACT_ENTITY.REPOSITORY_ID.eq(window.repositoryId())
                        : ARTIFACT_ENTITY.REPOSITORY_ID.eq(window.repositoryId())
                                .and(ARTIFACT_ENTITY.CREATED_AT.ge(window.cutoff()));
            }
            condition = condition == null ? term : condition.or(term);
        }
        if (condition == null) {
            // 没有任何窗口成立 → 用一个**恒假**条件表达「不存在符合条件的行」。
            // ⚠️ 不能返回 null（那等于「不过滤」）—— 语义会从「没有过期的」翻成「全部」。
            return QueryMethods.raw("1 = 0");
        }
        return condition;
    }

    // ────────────────────────── 映射 ──────────────────────────

    private ArtifactEntity toEntity(Artifact artifact) {
        ArtifactEntity entity = new ArtifactEntity();
        entity.setId(artifact.id());
        entity.setTenantId(artifact.tenantId());
        entity.setRepositoryId(artifact.repositoryId());
        entity.setVersion(artifact.version().value());
        entity.setKind(artifact.kind().name());
        entity.setFileType(artifact.fileType() == null ? null : artifact.fileType().name());
        entity.setStorageKey(artifact.storageKey());
        entity.setSha256(artifact.sha256().value());
        entity.setSizeBytes(artifact.sizeBytes());
        if (artifact.oci() != null) {
            entity.setOciRegistry(artifact.oci().registry());
            entity.setOciProject(artifact.oci().project());
            entity.setOciRepository(artifact.oci().repository());
            entity.setOciTag(artifact.oci().tag());
        }
        entity.setSourceRunId(artifact.sourceRunId());
        entity.setDescription(artifact.description());
        entity.setStatus(artifact.status().name());
        entity.setCreatedAt(artifact.createdAt());
        entity.setUpdatedAt(artifact.updatedAt());
        entity.setDeletedAt(artifact.deletedAt());
        return entity;
    }

    private Artifact toDomain(ArtifactEntity entity) {
        OciCoordinate oci = entity.getOciRegistry() == null
                ? null
                : new OciCoordinate(
                        entity.getOciRegistry(),
                        entity.getOciProject(),
                        entity.getOciRepository(),
                        entity.getOciTag());
        return Artifact.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getRepositoryId(),
                entity.getVersion(),
                ArtifactKind.valueOf(entity.getKind()),
                entity.getFileType(),
                entity.getStorageKey(),
                entity.getSha256(),
                entity.getSizeBytes() == null ? 0L : entity.getSizeBytes(),
                oci,
                entity.getSourceRunId(),
                entity.getDescription(),
                ArtifactStatus.valueOf(entity.getStatus()),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt());
    }
}
