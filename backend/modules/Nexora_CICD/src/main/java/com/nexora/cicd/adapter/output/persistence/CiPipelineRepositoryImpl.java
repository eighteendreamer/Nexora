package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiPipelineEntityTableDef.CI_PIPELINE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiPipelineEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiPipelineMapper;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.PipelineDefinition;
import com.nexora.cicd.domain.model.PipelineName;
import com.nexora.cicd.domain.model.PipelineTriggers;
import com.nexora.cicd.domain.repository.CiPipelineRepository;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 流水线仓储实现（{@code devops.ci_pipeline}）。
 *
 * <h2>⚠️⚠️ 两个 jsonb 列的往返（本类最承重的部分）</h2>
 * <ul>
 *   <li>写：{@code parsedJson} = {@code PipelineDefinition} 的 JSON 序列化；
 *       {@code triggers} = {@code PipelineTriggers} 的序列化（其中 {@code cron} 是
 *       <strong>裸字符串</strong>——{@code @JsonValue} 声明，MEMORY 5.6）；</li>
 *   <li>读：反序列化失败**不降级**（{@code INTERNAL_ERROR} 直说）——它是「库里数据异常」，
 *       吞掉只会让坏数据变成空定义继续跑（5.7 的「吞异常降级」禁令）。</li>
 * </ul>
 * ⚠️ {@link #findAllSchedulable} 的 jsonb 条件用**原生片段**
 * （{@code triggers->'schedule' IS NOT NULL}——M20 已有 {@code .and(String)} 的先例）。
 */
@Repository
public class CiPipelineRepositoryImpl implements CiPipelineRepository {

    private final CiPipelineMapper mapper;

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param mapper     流水线 Mapper
     * @param jsonMapper JSON 映射器（parsed / triggers 的 jsonb 往返）
     */
    public CiPipelineRepositoryImpl(CiPipelineMapper mapper, JsonMapper jsonMapper) {
        this.mapper = mapper;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public CiPipeline insert(CiPipeline pipeline) {
        CiPipelineEntity entity = toEntity(pipeline);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    CiErrorCode.CI_PIPELINE_NAME_DUPLICATE, "该仓库下已存在同名流水线");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<CiPipeline> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.ID.eq(id))
                .and(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<CiPipeline> findByName(long tenantId, long repositoryId, PipelineName name) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.REPOSITORY_ID.eq(repositoryId))
                .and(CI_PIPELINE_ENTITY.NAME.eq(name.value()))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull());
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<CiPipeline> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull())
                .orderBy(CI_PIPELINE_ENTITY.ID.asc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public List<CiPipeline> findAll(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull())
                .orderBy(CI_PIPELINE_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull());
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<CiPipeline> updateWithVersion(CiPipeline pipeline) {
        if (pipeline.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带流水线标识（id 不能为空）");
        }
        long expectedVersion = pipeline.version();
        CiPipelineEntity entity = toEntity(pipeline);
        entity.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_PIPELINE_ENTITY.ID.eq(pipeline.id()))
                .and(CI_PIPELINE_ENTITY.TENANT_ID.eq(pipeline.tenantId()))
                .and(CI_PIPELINE_ENTITY.VERSION.eq(expectedVersion));
        int rows;
        try {
            rows = mapper.updateByQuery(entity, false, wrapper);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    CiErrorCode.CI_PIPELINE_NAME_DUPLICATE, "该仓库下已存在同名流水线");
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
        CiPipelineEntity patch = new CiPipelineEntity();
        patch.setDeletedAt(deletedAt);
        patch.setUpdatedAt(deletedAt);
        patch.setUpdatedBy(operator);
        patch.setVersion(expectedVersion + 1);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_PIPELINE_ENTITY.ID.eq(id))
                .and(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.VERSION.eq(expectedVersion))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull());
        // ⚠️ 部分实体 → ignoreNulls = true（写 false 会把 jsonb 列写成 NULL——见 M17 事故注释）
        return mapper.updateByQuery(patch, true, wrapper) > 0;
    }

    @Override
    public List<CiPipeline> findEnabledByRepository(long tenantId, long repositoryId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_PIPELINE_ENTITY.REPOSITORY_ID.eq(repositoryId))
                .and(CI_PIPELINE_ENTITY.ENABLED.eq(true))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull())
                .orderBy(CI_PIPELINE_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public List<CiPipeline> findAllSchedulable() {
        // ⚠️ 不带租户（平台级调度）；jsonb 存在性判定下推到 SQL（原生片段——M20 先例）
        QueryWrapper query = QueryWrapper.create()
                .from(CI_PIPELINE_ENTITY)
                .where(CI_PIPELINE_ENTITY.ENABLED.eq(true))
                .and(CI_PIPELINE_ENTITY.DELETED_AT.isNull())
                .and("triggers->'schedule' IS NOT NULL")
                .orderBy(CI_PIPELINE_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    // ────────────────────────── 映射 ──────────────────────────

    private CiPipelineEntity toEntity(CiPipeline pipeline) {
        CiPipelineEntity entity = new CiPipelineEntity();
        entity.setId(pipeline.id());
        entity.setTenantId(pipeline.tenantId());
        entity.setRepositoryId(pipeline.repositoryId());
        entity.setName(pipeline.name().value());
        entity.setYamlText(pipeline.yamlText());
        entity.setParsedJson(serialize(pipeline.parsed(), "解析快照"));
        entity.setRevisionNo(pipeline.revisionNo());
        entity.setTriggers(serialize(pipeline.triggers(), "触发配置"));
        entity.setRunnerServerId(pipeline.runnerServerId());
        entity.setProjectId(pipeline.projectId());
        entity.setEnabled(pipeline.enabled());
        entity.setVersion(pipeline.version());
        entity.setCreatedBy(pipeline.createdBy());
        entity.setCreatedAt(pipeline.createdAt());
        entity.setUpdatedBy(pipeline.updatedBy());
        entity.setUpdatedAt(pipeline.updatedAt());
        entity.setDeletedAt(pipeline.deletedAt());
        return entity;
    }

    private CiPipeline toDomain(CiPipelineEntity entity) {
        return CiPipeline.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getRepositoryId(),
                new PipelineName(entity.getName()),
                entity.getYamlText(),
                deserialize(entity.getParsedJson(), PipelineDefinition.class, "解析快照"),
                entity.getRevisionNo(),
                deserialize(entity.getTriggers(), PipelineTriggers.class, "触发配置"),
                entity.getRunnerServerId(),
                entity.getProjectId(),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getCreatedBy(),
                entity.getUpdatedAt(),
                entity.getUpdatedBy(),
                entity.getDeletedAt());
    }

    private String serialize(Object value, String field) {
        try {
            return jsonMapper.writeValueAsString(value);
        } catch (JacksonException error) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, field + "序列化失败");
        }
    }

    private <T> T deserialize(String raw, Class<T> type, String field) {
        try {
            return jsonMapper.readValue(raw, type);
        } catch (JacksonException error) {
            // ⚠️ 不降级：坏数据直说（吞掉会把「数据异常」变成「空定义继续跑」）
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, field + "读取失败（数据异常）");
        }
    }
}
