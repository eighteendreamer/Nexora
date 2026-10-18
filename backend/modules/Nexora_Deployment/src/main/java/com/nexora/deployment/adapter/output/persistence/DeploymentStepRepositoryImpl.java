package com.nexora.deployment.adapter.output.persistence;

import static com.nexora.deployment.adapter.output.persistence.entity.table.DeploymentStepEntityTableDef.DEPLOYMENT_STEP_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.deployment.adapter.output.persistence.entity.DeploymentStepEntity;
import com.nexora.deployment.adapter.output.persistence.mapper.DeploymentStepMapper;
import com.nexora.deployment.domain.model.DeployStage;
import com.nexora.deployment.domain.model.DeployStepStatus;
import com.nexora.deployment.domain.model.DeploymentStep;
import com.nexora.deployment.domain.repository.DeploymentStepRepository;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 部署历史仓储实现（{@code devops.deployment_step}）。
 *
 * <p>⚠️ 只实现 {@code insert} 与 {@code findByRelease} —— append-only 的
 * <strong>形状</strong>保证（接口上没有 update / delete）。
 */
@Repository
public class DeploymentStepRepositoryImpl implements DeploymentStepRepository {

    private final DeploymentStepMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 部署历史 Mapper
     */
    public DeploymentStepRepositoryImpl(DeploymentStepMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public DeploymentStep insert(DeploymentStep step) {
        DeploymentStepEntity entity = toEntity(step);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public List<DeploymentStep> findByRelease(long tenantId, long releaseId) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOYMENT_STEP_ENTITY)
                .where(DEPLOYMENT_STEP_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOYMENT_STEP_ENTITY.RELEASE_ID.eq(releaseId))
                // ⚠️ 按 id 升序，不按 stage —— 健康检查重试有多条（04 §3.4）
                .orderBy(DEPLOYMENT_STEP_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    private DeploymentStepEntity toEntity(DeploymentStep step) {
        DeploymentStepEntity entity = new DeploymentStepEntity();
        entity.setId(step.id());
        entity.setTenantId(step.tenantId());
        entity.setReleaseId(step.releaseId());
        entity.setStage(step.stage().name());
        entity.setStatus(step.status().name());
        entity.setExitCode(step.exitCode());
        entity.setOutput(step.output());
        entity.setTruncated(step.truncated());
        entity.setStartedAt(step.startedAt());
        entity.setFinishedAt(step.finishedAt());
        entity.setCreatedAt(step.createdAt());
        return entity;
    }

    private DeploymentStep toDomain(DeploymentStepEntity entity) {
        return new DeploymentStep(
                entity.getId(),
                entity.getTenantId(),
                entity.getReleaseId(),
                DeployStage.valueOf(entity.getStage()),
                DeployStepStatus.valueOf(entity.getStatus()),
                entity.getExitCode(),
                entity.getOutput(),
                Boolean.TRUE.equals(entity.getTruncated()),
                entity.getStartedAt(),
                entity.getFinishedAt(),
                entity.getCreatedAt());
    }
}
