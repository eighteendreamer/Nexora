package com.nexora.ai.adapter.output.persistence;

import static com.nexora.ai.adapter.output.persistence.entity.table.AiAnalysisEntityTableDef.AI_ANALYSIS_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.ai.adapter.output.persistence.entity.AiAnalysisEntity;
import com.nexora.ai.adapter.output.persistence.mapper.AiAnalysisMapper;
import com.nexora.ai.domain.model.AiAnalysis;
import com.nexora.ai.domain.repository.AiAnalysisStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** 分析结论仓储实现（{@code platform.ai_analysis}）。 */
@Repository
public class AiAnalysisStoreImpl implements AiAnalysisStore {

    private final AiAnalysisMapper mapper;

    private final AiJson json;

    /**
     * 构造。
     *
     * @param mapper Mapper
     * @param json   jsonb 转换
     */
    public AiAnalysisStoreImpl(AiAnalysisMapper mapper, AiJson json) {
        this.mapper = mapper;
        this.json = json;
    }

    @Override
    public AiAnalysis insert(AiAnalysis analysis) {
        AiAnalysisEntity entity = new AiAnalysisEntity();
        entity.setTenantId(analysis.tenantId());
        entity.setSubject(analysis.subject());
        entity.setSummary(analysis.summary());
        entity.setFindings(json.writeFindings(analysis.findings()));
        entity.setInvocationId(analysis.invocationId());
        entity.setCreatedAt(analysis.createdAt());
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<AiAnalysis> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_ANALYSIS_ENTITY)
                .where(AI_ANALYSIS_ENTITY.ID.eq(id))
                .and(AI_ANALYSIS_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<AiAnalysis> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_ANALYSIS_ENTITY)
                .where(AI_ANALYSIS_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(AI_ANALYSIS_ENTITY.CREATED_AT.desc(), AI_ANALYSIS_ENTITY.ID.desc())
                .limit(Math.max(1, limit))
                .offset(Math.max(0, offset));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_ANALYSIS_ENTITY)
                .where(AI_ANALYSIS_ENTITY.TENANT_ID.eq(tenantId));
        return mapper.selectCountByQuery(query);
    }

    private AiAnalysis toDomain(AiAnalysisEntity entity) {
        return AiAnalysis.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getSubject(),
                entity.getSummary(),
                json.readFindings(entity.getFindings()),
                entity.getInvocationId() == null ? 0L : entity.getInvocationId(),
                entity.getCreatedAt());
    }
}
