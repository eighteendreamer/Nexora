package com.nexora.deployment.adapter.output.persistence;

import static com.nexora.deployment.adapter.output.persistence.entity.table.DeploymentReleaseEntityTableDef.DEPLOYMENT_RELEASE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.adapter.output.persistence.entity.DeploymentReleaseEntity;
import com.nexora.deployment.adapter.output.persistence.mapper.DeploymentReleaseMapper;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.ArtifactRef;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeploymentRelease;
import com.nexora.deployment.domain.model.ProtectionLevel;
import com.nexora.deployment.domain.model.ReleaseKind;
import com.nexora.deployment.domain.model.ReleaseStatus;
import com.nexora.deployment.domain.repository.DeploymentReleaseRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 发布单仓储实现（{@code devops.deployment_release}）。
 *
 * <h2>⚠️⚠️ {@link #transition} 是<strong>唯一</strong>的状态写路径</h2>
 * <p>`WHERE id = ? AND tenant_id = ? AND status = <期望值>` ——
 * 影响 0 行 = 被别人抢先 → 返回 {@code false}，调用方**跳过，不是报错**
 * （{@code MEMORY.md} 4.15）。
 *
 * <p>⚠️ 这里用 {@code ignoreNulls = false}（<strong>全字段写</strong>）：
 * 拒绝时要把 `approved_by` 写成 NULL、取消时要把 `reject_reason` 清空 ——
 * 用 {@code true} 会让「置空」静默失效（{@code MEMORY.md} 2.8 的 `updateByQuery` 陷阱）。
 *
 * <h2>⚠️ 并发闸门的 409 有<strong>两条</strong>路</h2>
 * <p>① 服务层先查 {@link #findActiveByTarget}（能给出「在跑那条的 id」）；
 * ② 库层部分唯一索引 {@code uk_deployment_release_active}（真正的闸门）。
 * ②的翻译在这里，但<strong>不做后续查询</strong>：PG 唯一冲突后当前事务已中止，
 * 同事务内的任何查询都会报 `25P02`（{@code MEMORY.md} 2.24③）。
 */
@Repository
public class DeploymentReleaseRepositoryImpl implements DeploymentReleaseRepository {

    private final DeploymentReleaseMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 发布单 Mapper
     */
    public DeploymentReleaseRepositoryImpl(DeploymentReleaseMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public DeploymentRelease insert(DeploymentRelease release) {
        DeploymentReleaseEntity entity = toEntity(release);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            // ⚠️ 唯一可能冲突的是 uk_deployment_release_active（另一个唯一键是主键）
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_ALREADY_ACTIVE,
                    "该部署目标已有进行中的发布（等它结束或先取消）");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<DeploymentRelease> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOYMENT_RELEASE_ENTITY)
                .where(DEPLOYMENT_RELEASE_ENTITY.ID.eq(id))
                .and(DEPLOYMENT_RELEASE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<DeploymentRelease> findPage(
            long tenantId,
            Long targetId,
            Long environmentId,
            ReleaseStatus status,
            int offset,
            int limit) {
        QueryWrapper query = baseQuery(tenantId, targetId, environmentId, status)
                .orderBy(DEPLOYMENT_RELEASE_ENTITY.CREATED_AT.desc(), DEPLOYMENT_RELEASE_ENTITY.ID.desc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, Long targetId, Long environmentId, ReleaseStatus status) {
        return mapper.selectCountByQuery(baseQuery(tenantId, targetId, environmentId, status));
    }

    @Override
    public Optional<DeploymentRelease> findActiveByTarget(long tenantId, long targetId) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOYMENT_RELEASE_ENTITY)
                .where(DEPLOYMENT_RELEASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOYMENT_RELEASE_ENTITY.TARGET_ID.eq(targetId))
                .and(DEPLOYMENT_RELEASE_ENTITY.STATUS.in(
                        ReleaseStatus.PENDING_APPROVAL.name(),
                        ReleaseStatus.APPROVED.name(),
                        ReleaseStatus.RUNNING.name()))
                .orderBy(DEPLOYMENT_RELEASE_ENTITY.ID.asc());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<DeploymentRelease> findLastSucceeded(long tenantId, long targetId) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOYMENT_RELEASE_ENTITY)
                .where(DEPLOYMENT_RELEASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOYMENT_RELEASE_ENTITY.TARGET_ID.eq(targetId))
                .and(DEPLOYMENT_RELEASE_ENTITY.STATUS.eq(ReleaseStatus.SUCCEEDED.name()))
                .orderBy(DEPLOYMENT_RELEASE_ENTITY.ID.desc())
                .limit(1);
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<DeploymentRelease> findPreviousSucceeded(
            long tenantId, long targetId, Long beforeReleaseId) {
        if (beforeReleaseId == null) {
            return findLastSucceeded(tenantId, targetId);
        }
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOYMENT_RELEASE_ENTITY)
                .where(DEPLOYMENT_RELEASE_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOYMENT_RELEASE_ENTITY.TARGET_ID.eq(targetId))
                .and(DEPLOYMENT_RELEASE_ENTITY.STATUS.eq(ReleaseStatus.SUCCEEDED.name()))
                .and(DEPLOYMENT_RELEASE_ENTITY.ID.lt(beforeReleaseId))
                .orderBy(DEPLOYMENT_RELEASE_ENTITY.ID.desc())
                .limit(1);
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public int failOrphanedRunning(java.time.Instant now) {
        DeploymentReleaseEntity patch = new DeploymentReleaseEntity();
        patch.setStatus(ReleaseStatus.FAILED.name());
        patch.setFailedStage(DeployStage.PRE_CHECK.name());
        patch.setFinishedAt(now);
        patch.setUpdatedAt(now);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPLOYMENT_RELEASE_ENTITY.STATUS.eq(ReleaseStatus.RUNNING.name()));
        return mapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public boolean transition(DeploymentRelease release, ReleaseStatus expectedStatus) {
        if (release.id() == null) {
            throw new IllegalArgumentException("状态迁移必须携带发布标识（id 不能为空）");
        }
        DeploymentReleaseEntity entity = toEntity(release);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPLOYMENT_RELEASE_ENTITY.ID.eq(release.id()))
                .and(DEPLOYMENT_RELEASE_ENTITY.TENANT_ID.eq(release.tenantId()))
                .and(DEPLOYMENT_RELEASE_ENTITY.STATUS.eq(expectedStatus.name()));
        // ⚠️ ignoreNulls = false：拒绝要写 NULL、取消要清 reject_reason（置空不能静默失效）
        return mapper.updateByQuery(entity, false, wrapper) > 0;
    }

    // ────────────────────────── 内部 ──────────────────────────

    private QueryWrapper baseQuery(
            long tenantId, Long targetId, Long environmentId, ReleaseStatus status) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOYMENT_RELEASE_ENTITY)
                .where(DEPLOYMENT_RELEASE_ENTITY.TENANT_ID.eq(tenantId));
        if (targetId != null) {
            query.and(DEPLOYMENT_RELEASE_ENTITY.TARGET_ID.eq(targetId));
        }
        if (environmentId != null) {
            query.and(DEPLOYMENT_RELEASE_ENTITY.ENVIRONMENT_ID.eq(environmentId));
        }
        if (status != null) {
            query.and(DEPLOYMENT_RELEASE_ENTITY.STATUS.eq(status.name()));
        }
        return query;
    }

    private DeploymentReleaseEntity toEntity(DeploymentRelease release) {
        DeploymentReleaseEntity entity = new DeploymentReleaseEntity();
        entity.setId(release.id());
        entity.setTenantId(release.tenantId());
        entity.setTargetId(release.targetId());
        entity.setTargetNameSnapshot(release.targetNameSnapshot());
        entity.setEnvironmentId(release.environmentId());
        entity.setEnvironmentNameSnapshot(release.environmentNameSnapshot());
        entity.setProtectionSnapshot(release.protectionSnapshot().name());
        entity.setVersionLabel(release.versionLabel().value());
        entity.setArtifactRef(release.artifactRef() == null ? null : release.artifactRef().value());
        entity.setKind(release.kind().name());
        entity.setRollbackOfReleaseId(release.rollbackOfReleaseId());
        entity.setStatus(release.status().name());
        entity.setRequestedBy(release.requestedBy());
        entity.setRequestedAt(release.requestedAt());
        entity.setApprovedBy(release.approvedBy());
        entity.setApprovedAt(release.approvedAt());
        entity.setRejectReason(release.rejectReason());
        entity.setStartedAt(release.startedAt());
        entity.setFinishedAt(release.finishedAt());
        entity.setFailedStage(release.failedStage() == null ? null : release.failedStage().name());
        entity.setCreatedAt(release.createdAt());
        entity.setUpdatedAt(release.updatedAt());
        return entity;
    }

    private DeploymentRelease toDomain(DeploymentReleaseEntity entity) {
        return DeploymentRelease.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getTargetId(),
                entity.getTargetNameSnapshot(),
                entity.getEnvironmentId(),
                entity.getEnvironmentNameSnapshot(),
                ProtectionLevel.valueOf(entity.getProtectionSnapshot()),
                entity.getVersionLabel(),
                ArtifactRef.of(entity.getArtifactRef()).value(),
                ReleaseKind.valueOf(entity.getKind()),
                entity.getRollbackOfReleaseId(),
                ReleaseStatus.valueOf(entity.getStatus()),
                entity.getRequestedBy(),
                entity.getRequestedAt(),
                entity.getApprovedBy(),
                entity.getApprovedAt(),
                entity.getRejectReason(),
                entity.getStartedAt(),
                entity.getFinishedAt(),
                entity.getFailedStage() == null ? null : DeployStage.valueOf(entity.getFailedStage()),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
