package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiVariableEntityTableDef.CI_VARIABLE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiVariableEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiVariableMapper;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiVariable;
import com.nexora.cicd.domain.model.VariableKey;
import com.nexora.cicd.domain.model.VariableValue;
import com.nexora.cicd.domain.repository.CiVariableRepository;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 变量仓储实现（{@code devops.ci_variable}）。
 *
 * <p>⚠️ 作用域（可空 {@code pipelineId}）的三种谓词形态都在本类：
 * 等值（作用域内点查）/ 不过滤（列表端点）/ <strong>IS NULL OR =</strong>
 * （执行期注入的「租户级 + pipeline 级」——{@code COALESCE(pipeline_id, 0)} 索引的语义对应物）。
 */
@Repository
public class CiVariableRepositoryImpl implements CiVariableRepository {

    private final CiVariableMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 变量 Mapper
     */
    public CiVariableRepositoryImpl(CiVariableMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public CiVariable insert(CiVariable variable) {
        CiVariableEntity entity = toEntity(variable);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            // 「同键同作用域唯一」的竞态兜底（服务层预检查与这里之间的并发——没有翻译会变 500）
            throw new NexoraException(
                    CiErrorCode.CI_SECRET_KEY_CONFLICT, "同名键已存在（同一作用域内）");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<CiVariable> findByKey(long tenantId, Long pipelineId, VariableKey key) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_VARIABLE_ENTITY)
                .where(CI_VARIABLE_ENTITY.TENANT_ID.eq(tenantId))
                .and(scopeEquals(pipelineId))
                .and(CI_VARIABLE_ENTITY.VARIABLE_KEY.eq(key.value()));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<CiVariable> findPage(long tenantId, Long pipelineId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_VARIABLE_ENTITY)
                .where(CI_VARIABLE_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId != null) {
            // 列表端点的「按作用域筛选」是**精确作用域**（不是 IS NULL OR——那是执行期注入的口径）
            query = query.and(CI_VARIABLE_ENTITY.PIPELINE_ID.eq(pipelineId));
        }
        query = query.orderBy(CI_VARIABLE_ENTITY.ID.asc()).limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, Long pipelineId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_VARIABLE_ENTITY)
                .where(CI_VARIABLE_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId != null) {
            query = query.and(CI_VARIABLE_ENTITY.PIPELINE_ID.eq(pipelineId));
        }
        return mapper.selectCountByQuery(query);
    }

    @Override
    public List<CiVariable> findForScope(long tenantId, Long pipelineId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_VARIABLE_ENTITY)
                .where(CI_VARIABLE_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId == null) {
            query = query.and(CI_VARIABLE_ENTITY.PIPELINE_ID.isNull());
        } else {
            query = query.and(
                    CI_VARIABLE_ENTITY.PIPELINE_ID.isNull()
                            .or(CI_VARIABLE_ENTITY.PIPELINE_ID.eq(pipelineId)));
        }
        query = query.orderBy(CI_VARIABLE_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<CiVariable> updateWithVersion(CiVariable variable) {
        if (variable.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带变量标识（id 不能为空）");
        }
        long expectedVersion = variable.version();
        CiVariableEntity entity = toEntity(variable);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_VARIABLE_ENTITY.ID.eq(variable.id()))
                .and(CI_VARIABLE_ENTITY.TENANT_ID.eq(variable.tenantId()))
                .and(CI_VARIABLE_ENTITY.VERSION.eq(expectedVersion));
        int rows = mapper.updateByQuery(entity, false, wrapper);
        if (rows == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    @Override
    public boolean delete(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .where(CI_VARIABLE_ENTITY.ID.eq(id))
                .and(CI_VARIABLE_ENTITY.TENANT_ID.eq(tenantId));
        return mapper.deleteByQuery(query) > 0;
    }

    // ────────────────────────── 映射 ──────────────────────────

    private static com.mybatisflex.core.query.QueryCondition scopeEquals(Long pipelineId) {
        return pipelineId == null
                ? CI_VARIABLE_ENTITY.PIPELINE_ID.isNull()
                : CI_VARIABLE_ENTITY.PIPELINE_ID.eq(pipelineId);
    }

    private CiVariableEntity toEntity(CiVariable variable) {
        CiVariableEntity entity = new CiVariableEntity();
        entity.setId(variable.id());
        entity.setTenantId(variable.tenantId());
        entity.setPipelineId(variable.pipelineId());
        entity.setVariableKey(variable.key().value());
        entity.setVariableValue(variable.value().value());
        entity.setVersion(variable.version());
        entity.setCreatedBy(variable.createdBy());
        entity.setCreatedAt(variable.createdAt());
        entity.setUpdatedBy(variable.updatedBy());
        entity.setUpdatedAt(variable.updatedAt());
        return entity;
    }

    private CiVariable toDomain(CiVariableEntity entity) {
        return CiVariable.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getPipelineId(),
                new VariableKey(entity.getVariableKey()),
                new VariableValue(entity.getVariableValue()),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy());
    }
}
