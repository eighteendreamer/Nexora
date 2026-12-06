package com.nexora.deployment.adapter.output.persistence;

import static com.nexora.deployment.adapter.output.persistence.entity.table.DeployTargetEntityTableDef.DEPLOY_TARGET_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.adapter.output.persistence.entity.DeployTargetEntity;
import com.nexora.deployment.adapter.output.persistence.mapper.DeployTargetMapper;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployTarget;
import com.nexora.deployment.domain.repository.DeployTargetRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 部署目标仓储实现（{@code devops.deployment_target}）。
 *
 * <h2>⚠️ 软删后的名字释放</h2>
 * <p>库层是<strong>部分</strong>唯一索引（{@code WHERE deleted_at IS NULL}）——
 * 因此「删掉再建同名」是合法的，而「两个未删的同名」不可能存在。
 * 所有读都带 {@code deleted_at IS NULL}（软删的目标对用户不存在）。
 */
@Repository
public class DeployTargetRepositoryImpl implements DeployTargetRepository {

    private final DeployTargetMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 目标 Mapper
     */
    public DeployTargetRepositoryImpl(DeployTargetMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public DeployTarget insert(DeployTarget target) {
        DeployTargetEntity entity = toEntity(target);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_NAME_DUPLICATE,
                    "该环境下已存在同名部署目标：" + target.name().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<DeployTarget> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOY_TARGET_ENTITY)
                .where(DEPLOY_TARGET_ENTITY.ID.eq(id))
                .and(DEPLOY_TARGET_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOY_TARGET_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<DeployTarget> findPage(long tenantId, Long environmentId, int offset, int limit) {
        QueryWrapper query = baseQuery(tenantId, environmentId)
                .orderBy(DEPLOY_TARGET_ENTITY.ID.asc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, Long environmentId) {
        return mapper.selectCountByQuery(baseQuery(tenantId, environmentId));
    }

    @Override
    public long countByEnvironment(long tenantId, long environmentId) {
        return count(tenantId, environmentId);
    }

    @Override
    public Optional<DeployTarget> updateWithVersion(DeployTarget target) {
        if (target.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带目标标识（id 不能为空）");
        }
        long expectedVersion = target.version();
        DeployTargetEntity entity = toEntity(target);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPLOY_TARGET_ENTITY.ID.eq(target.id()))
                .and(DEPLOY_TARGET_ENTITY.TENANT_ID.eq(target.tenantId()))
                .and(DEPLOY_TARGET_ENTITY.VERSION.eq(expectedVersion))
                .and(DEPLOY_TARGET_ENTITY.DELETED_AT.isNull());
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_NAME_DUPLICATE,
                    "该环境下已存在同名部署目标：" + target.name().value());
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean softDelete(long tenantId, long id, long expectedVersion, Instant at) {
        Instant deletedAt = at == null ? Instant.now() : at;
        DeployTargetEntity patch = new DeployTargetEntity();
        patch.setDeletedAt(deletedAt);
        patch.setUpdatedAt(deletedAt);
        patch.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPLOY_TARGET_ENTITY.ID.eq(id))
                .and(DEPLOY_TARGET_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOY_TARGET_ENTITY.VERSION.eq(expectedVersion))
                .and(DEPLOY_TARGET_ENTITY.DELETED_AT.isNull());
        // ⚠️ 部分实体 → ignoreNulls = true（写 false 会把五段命令写成 NULL —— M17 事故同族）
        return mapper.updateByQuery(patch, true, wrapper) > 0;
    }

    // ────────────────────────── 内部 ──────────────────────────

    private QueryWrapper baseQuery(long tenantId, Long environmentId) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOY_TARGET_ENTITY)
                .where(DEPLOY_TARGET_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOY_TARGET_ENTITY.DELETED_AT.isNull());
        if (environmentId != null) {
            query.and(DEPLOY_TARGET_ENTITY.ENVIRONMENT_ID.eq(environmentId));
        }
        return query;
    }

    private DeployTargetEntity toEntity(DeployTarget target) {
        DeployTargetEntity entity = new DeployTargetEntity();
        entity.setId(target.id());
        entity.setTenantId(target.tenantId());
        entity.setEnvironmentId(target.environmentId());
        entity.setServerId(target.serverId());
        entity.setProjectId(target.projectId());
        entity.setName(target.name().value());
        entity.setDeployPath(target.deployPath().value());
        entity.setPreCheckCommand(valueOf(target.preCheckCommand()));
        entity.setBackupCommand(valueOf(target.backupCommand()));
        entity.setDeployCommand(valueOf(target.deployCommand()));
        entity.setHealthCheckCommand(valueOf(target.healthCheckCommand()));
        entity.setRollbackCommand(valueOf(target.rollbackCommand()));
        entity.setHealthCheckRetries(target.healthCheckRetries());
        entity.setHealthCheckIntervalSeconds(target.healthCheckIntervalSeconds());
        entity.setEnabled(target.enabled());
        entity.setVersion(target.version());
        entity.setCreatedAt(target.createdAt());
        entity.setUpdatedAt(target.updatedAt());
        entity.setDeletedAt(target.deletedAt());
        return entity;
    }

    private DeployTarget toDomain(DeployTargetEntity entity) {
        return DeployTarget.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getEnvironmentId(),
                entity.getServerId(),
                entity.getProjectId(),
                entity.getName(),
                entity.getDeployPath(),
                entity.getPreCheckCommand(),
                entity.getBackupCommand(),
                entity.getDeployCommand(),
                entity.getHealthCheckCommand(),
                entity.getRollbackCommand(),
                entity.getHealthCheckRetries(),
                entity.getHealthCheckIntervalSeconds(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getDeletedAt());
    }

    private static String valueOf(com.nexora.deployment.domain.model.DeployCommand command) {
        return command == null ? null : command.value();
    }
}
