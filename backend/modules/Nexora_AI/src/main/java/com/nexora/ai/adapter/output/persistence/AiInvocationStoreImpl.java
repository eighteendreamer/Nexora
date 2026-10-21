package com.nexora.ai.adapter.output.persistence;

import static com.nexora.ai.adapter.output.persistence.entity.table.AiInvocationEntityTableDef.AI_INVOCATION_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.ai.adapter.output.persistence.entity.AiInvocationEntity;
import com.nexora.ai.adapter.output.persistence.mapper.AiInvocationMapper;
import com.nexora.ai.domain.model.AiInvocation;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.InvocationStatus;
import com.nexora.ai.domain.model.PromptDigest;
import com.nexora.ai.domain.model.TokenUsage;
import com.nexora.ai.domain.repository.AiInvocationStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 调用记录仓储实现（{@code platform.ai_invocation} —— <b>append-only</b>）。
 *
 * <p>⚠️ 本类**没有** update / delete：记录是事实（{@code 02} §4.2）。
 */
@Repository
public class AiInvocationStoreImpl implements AiInvocationStore {

    private final AiInvocationMapper mapper;

    /**
     * 构造。
     *
     * @param mapper Mapper
     */
    public AiInvocationStoreImpl(AiInvocationMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public AiInvocation insert(AiInvocation invocation) {
        AiInvocationEntity entity = new AiInvocationEntity();
        entity.setTenantId(invocation.tenantId());
        entity.setProviderId(invocation.providerId());
        entity.setProviderCode(invocation.providerCode());
        entity.setModel(invocation.model());
        entity.setPurpose(invocation.purpose().name());
        entity.setStatus(invocation.status().name());
        entity.setPromptTokens(invocation.usage().promptTokens());
        entity.setCompletionTokens(invocation.usage().completionTokens());
        entity.setTokensEstimated(invocation.usage().estimated());
        entity.setLatencyMs(invocation.latencyMs());
        entity.setErrorCode(invocation.errorCode());
        entity.setRequestDigest(invocation.requestDigest().value());
        entity.setCreatedAt(invocation.createdAt());
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<AiInvocation> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_INVOCATION_ENTITY)
                .where(AI_INVOCATION_ENTITY.ID.eq(id))
                .and(AI_INVOCATION_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<AiInvocation> findPage(
            long tenantId, InvocationPurpose purpose, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_INVOCATION_ENTITY)
                .where(AI_INVOCATION_ENTITY.TENANT_ID.eq(tenantId));
        if (purpose != null) {
            query.and(AI_INVOCATION_ENTITY.PURPOSE.eq(purpose.name()));
        }
        query.orderBy(AI_INVOCATION_ENTITY.CREATED_AT.desc(), AI_INVOCATION_ENTITY.ID.desc())
                .limit(Math.max(1, limit))
                .offset(Math.max(0, offset));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, InvocationPurpose purpose) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_INVOCATION_ENTITY)
                .where(AI_INVOCATION_ENTITY.TENANT_ID.eq(tenantId));
        if (purpose != null) {
            query.and(AI_INVOCATION_ENTITY.PURPOSE.eq(purpose.name()));
        }
        return mapper.selectCountByQuery(query);
    }

    @Override
    public long countSince(long tenantId, Instant since, InvocationStatus status) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_INVOCATION_ENTITY)
                .where(AI_INVOCATION_ENTITY.TENANT_ID.eq(tenantId))
                .and(AI_INVOCATION_ENTITY.CREATED_AT.ge(since));
        if (status != null) {
            query.and(AI_INVOCATION_ENTITY.STATUS.eq(status.name()));
        }
        return mapper.selectCountByQuery(query);
    }

    private AiInvocation toDomain(AiInvocationEntity entity) {
        return AiInvocation.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getProviderId() == null ? 0L : entity.getProviderId(),
                entity.getProviderCode(),
                entity.getModel(),
                InvocationPurpose.valueOf(entity.getPurpose()),
                InvocationStatus.valueOf(entity.getStatus()),
                new TokenUsage(
                        entity.getPromptTokens() == null ? 0 : entity.getPromptTokens(),
                        entity.getCompletionTokens() == null ? 0 : entity.getCompletionTokens(),
                        Boolean.TRUE.equals(entity.getTokensEstimated())),
                entity.getLatencyMs() == null ? 0 : entity.getLatencyMs(),
                entity.getErrorCode(),
                new PromptDigest(entity.getRequestDigest()),
                entity.getCreatedAt());
    }
}
