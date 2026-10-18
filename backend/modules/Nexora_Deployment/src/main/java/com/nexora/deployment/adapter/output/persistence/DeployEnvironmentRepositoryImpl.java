package com.nexora.deployment.adapter.output.persistence;

import static com.nexora.deployment.adapter.output.persistence.entity.table.DeployEnvironmentEntityTableDef.DEPLOY_ENVIRONMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.adapter.output.persistence.entity.DeployEnvironmentEntity;
import com.nexora.deployment.adapter.output.persistence.mapper.DeployEnvironmentMapper;
import com.nexora.deployment.domain.DeployErrorCode;
import com.nexora.deployment.domain.model.DeployEnvironment;
import com.nexora.deployment.domain.model.ProtectionLevel;
import com.nexora.deployment.domain.repository.DeployEnvironmentRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 环境仓储实现（{@code devops.deployment_environment}）。
 *
 * <h2>⚠️ 重名只有一处翻译</h2>
 * <p>{@code DuplicateKeyException} → 409 {@code DEPLOY_ENVIRONMENT_NAME_DUPLICATE}。
 * 不在服务层判「先查再插」：那是**两个事务之间的竞态**（查完到插入之间别人插了一条），
 * 库层唯一索引才是真正的闸门。
 */
@Repository
public class DeployEnvironmentRepositoryImpl implements DeployEnvironmentRepository {

    private final DeployEnvironmentMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 环境 Mapper
     */
    public DeployEnvironmentRepositoryImpl(DeployEnvironmentMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public DeployEnvironment insert(DeployEnvironment environment) {
        DeployEnvironmentEntity entity = toEntity(environment);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_ENVIRONMENT_NAME_DUPLICATE,
                    "已存在同名部署环境：" + environment.name().value());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<DeployEnvironment> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOY_ENVIRONMENT_ENTITY)
                .where(DEPLOY_ENVIRONMENT_ENTITY.ID.eq(id))
                .and(DEPLOY_ENVIRONMENT_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<DeployEnvironment> findByName(long tenantId, String name) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOY_ENVIRONMENT_ENTITY)
                .where(DEPLOY_ENVIRONMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(DEPLOY_ENVIRONMENT_ENTITY.NAME.eq(name));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<DeployEnvironment> findAll(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(DEPLOY_ENVIRONMENT_ENTITY)
                .where(DEPLOY_ENVIRONMENT_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(DEPLOY_ENVIRONMENT_ENTITY.NAME.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<DeployEnvironment> updateWithVersion(DeployEnvironment environment) {
        if (environment.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带环境标识（id 不能为空）");
        }
        long expectedVersion = environment.version();
        DeployEnvironmentEntity entity = toEntity(environment);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DEPLOY_ENVIRONMENT_ENTITY.ID.eq(environment.id()))
                .and(DEPLOY_ENVIRONMENT_ENTITY.TENANT_ID.eq(environment.tenantId()))
                .and(DEPLOY_ENVIRONMENT_ENTITY.VERSION.eq(expectedVersion));
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_ENVIRONMENT_NAME_DUPLICATE,
                    "已存在同名部署环境：" + environment.name().value());
        }
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    // ────────────────────────── 映射 ──────────────────────────

    private DeployEnvironmentEntity toEntity(DeployEnvironment environment) {
        DeployEnvironmentEntity entity = new DeployEnvironmentEntity();
        entity.setId(environment.id());
        entity.setTenantId(environment.tenantId());
        entity.setName(environment.name().value());
        entity.setProtectionLevel(environment.protectionLevel().name());
        entity.setDescription(environment.description());
        entity.setVersion(environment.version());
        entity.setCreatedAt(environment.createdAt());
        entity.setUpdatedAt(environment.updatedAt());
        return entity;
    }

    private DeployEnvironment toDomain(DeployEnvironmentEntity entity) {
        return DeployEnvironment.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getName(),
                ProtectionLevel.valueOf(entity.getProtectionLevel()),
                entity.getDescription(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
