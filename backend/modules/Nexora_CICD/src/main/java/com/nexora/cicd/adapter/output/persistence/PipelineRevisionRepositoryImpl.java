package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiRevisionEntityTableDef.CI_REVISION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRevisionEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiRevisionMapper;
import com.nexora.cicd.domain.model.PipelineRevision;
import com.nexora.cicd.domain.repository.PipelineRevisionRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 定义修订仓储实现（{@code devops.ci_pipeline_revision}）。
 *
 * <p>⚠️ **没有修改路径**（append-only 的架构断言——照 M17 历史仓储）：
 * 本类只有 insert / 点查 / 保留期删除。
 */
@Repository
public class PipelineRevisionRepositoryImpl implements PipelineRevisionRepository {

    private final CiRevisionMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 修订 Mapper
     */
    public PipelineRevisionRepositoryImpl(CiRevisionMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public PipelineRevision insert(PipelineRevision revision) {
        CiRevisionEntity entity = toEntity(revision);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<PipelineRevision> findByPipelineAndRevision(long pipelineId, int revisionNo) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_REVISION_ENTITY)
                .where(CI_REVISION_ENTITY.PIPELINE_ID.eq(pipelineId))
                .and(CI_REVISION_ENTITY.REVISION_NO.eq(revisionNo));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public long deleteCreatedBefore(long tenantId, Instant cutoff) {
        // ⚠️ `created_at < ?` 即 epoch 比较（服务端按时间点判界——不用 extract）。
        QueryWrapper query = QueryWrapper.create()
                .where(CI_REVISION_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_REVISION_ENTITY.CREATED_AT.lt(cutoff));
        return mapper.deleteByQuery(query);
    }

    private CiRevisionEntity toEntity(PipelineRevision revision) {
        CiRevisionEntity entity = new CiRevisionEntity();
        entity.setId(revision.id());
        entity.setTenantId(revision.tenantId());
        entity.setPipelineId(revision.pipelineId());
        entity.setRevisionNo(revision.revisionNo());
        entity.setYamlText(revision.yamlText());
        entity.setCreatedBy(revision.createdBy());
        entity.setCreatedAt(revision.createdAt());
        return entity;
    }

    private PipelineRevision toDomain(CiRevisionEntity entity) {
        return new PipelineRevision(
                entity.getId(),
                entity.getTenantId(),
                entity.getPipelineId(),
                entity.getRevisionNo(),
                entity.getYamlText(),
                entity.getCreatedBy(),
                entity.getCreatedAt());
    }
}
