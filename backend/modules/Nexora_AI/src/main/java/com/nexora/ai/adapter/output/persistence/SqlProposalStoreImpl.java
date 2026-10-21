package com.nexora.ai.adapter.output.persistence;

import static com.nexora.ai.adapter.output.persistence.entity.table.AiSqlProposalEntityTableDef.AI_SQL_PROPOSAL_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.ai.adapter.output.persistence.entity.AiSqlProposalEntity;
import com.nexora.ai.adapter.output.persistence.mapper.AiSqlProposalMapper;
import com.nexora.ai.domain.model.ProposalStatus;
import com.nexora.ai.domain.model.SqlProposal;
import com.nexora.ai.domain.repository.SqlProposalStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/** SQL 提案仓储实现（{@code platform.ai_sql_proposal}）。 */
@Repository
public class SqlProposalStoreImpl implements SqlProposalStore {

    private final AiSqlProposalMapper mapper;

    /**
     * 构造。
     *
     * @param mapper Mapper
     */
    public SqlProposalStoreImpl(AiSqlProposalMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public SqlProposal insert(SqlProposal proposal) {
        AiSqlProposalEntity entity = toEntity(proposal);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<SqlProposal> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_SQL_PROPOSAL_ENTITY)
                .where(AI_SQL_PROPOSAL_ENTITY.ID.eq(id))
                .and(AI_SQL_PROPOSAL_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<SqlProposal> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_SQL_PROPOSAL_ENTITY)
                .where(AI_SQL_PROPOSAL_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(AI_SQL_PROPOSAL_ENTITY.CREATED_AT.desc(), AI_SQL_PROPOSAL_ENTITY.ID.desc())
                .limit(Math.max(1, limit))
                .offset(Math.max(0, offset));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(AI_SQL_PROPOSAL_ENTITY)
                .where(AI_SQL_PROPOSAL_ENTITY.TENANT_ID.eq(tenantId));
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<SqlProposal> updateWithVersion(SqlProposal proposal) {
        if (proposal.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带标识（id 不能为空）");
        }
        long expected = proposal.version();
        AiSqlProposalEntity entity = toEntity(proposal);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(AI_SQL_PROPOSAL_ENTITY.ID.eq(proposal.id()))
                .and(AI_SQL_PROPOSAL_ENTITY.VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    private AiSqlProposalEntity toEntity(SqlProposal proposal) {
        AiSqlProposalEntity entity = new AiSqlProposalEntity();
        entity.setId(proposal.id());
        entity.setTenantId(proposal.tenantId());
        entity.setConnectionId(proposal.connectionId());
        entity.setNaturalLanguage(proposal.naturalLanguage());
        entity.setGeneratedSql(proposal.generatedSql());
        entity.setValidationPassed(proposal.validationPassed());
        entity.setValidationMessage(proposal.validationMessage());
        entity.setStatus(proposal.status().name());
        entity.setExecutedRows(proposal.executedRows());
        entity.setInvocationId(proposal.invocationId());
        entity.setVersion(proposal.version());
        entity.setCreatedAt(proposal.createdAt());
        entity.setUpdatedAt(proposal.updatedAt());
        return entity;
    }

    private SqlProposal toDomain(AiSqlProposalEntity entity) {
        return SqlProposal.restore(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getConnectionId() == null ? 0L : entity.getConnectionId(),
                entity.getNaturalLanguage(),
                entity.getGeneratedSql(),
                Boolean.TRUE.equals(entity.getValidationPassed()),
                entity.getValidationMessage(),
                ProposalStatus.valueOf(entity.getStatus()),
                entity.getExecutedRows(),
                entity.getInvocationId() == null ? 0L : entity.getInvocationId(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
