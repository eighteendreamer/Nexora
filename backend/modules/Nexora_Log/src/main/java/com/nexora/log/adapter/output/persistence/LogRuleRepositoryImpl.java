package com.nexora.log.adapter.output.persistence;

import static com.nexora.log.adapter.output.persistence.entity.table.LogRuleEntityTableDef.LOG_RULE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.adapter.output.persistence.entity.LogRuleEntity;
import com.nexora.log.adapter.output.persistence.mapper.LogRuleMapper;
import com.nexora.log.domain.LogErrorCode;
import com.nexora.log.domain.model.AlertSeverity;
import com.nexora.log.domain.model.ConditionKind;
import com.nexora.log.domain.model.LogRule;
import com.nexora.log.domain.repository.LogRuleRepository;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 日志规则仓储实现（{@code observability.log_rule}）。
 *
 * <p>⚠️ {@code channels} 的 {@code String[] ↔ List<String>} 转换在本层；
 * 类型处理器在实体上声明（{@code StringArrayTypeHandler}，来自 Core）。
 * <p>⚠️ 更新用 {@code ignoreNulls = false}：{@code pattern} 的 NULL 是真实语义
 * （VOLUME 规则），旧值残留会被 {@code ck_log_rule_shape} 拒掉。
 */
@Repository
public class LogRuleRepositoryImpl implements LogRuleRepository {

    private final LogRuleMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 规则 Mapper
     */
    public LogRuleRepositoryImpl(LogRuleMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public LogRule insert(LogRule rule) {
        LogRuleEntity entity = toEntity(rule);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_NAME_DUPLICATE, "已存在同名日志规则");
        }
        return toDomain(entity);
    }

    @Override
    public Optional<LogRule> findById(long tenantId, long ruleId) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_RULE_ENTITY)
                .where(LOG_RULE_ENTITY.ID.eq(ruleId))
                .and(LOG_RULE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(LogRuleRepositoryImpl::toDomain);
    }

    @Override
    public Optional<LogRule> updateWithVersion(LogRule rule) {
        if (rule.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带规则标识（id 不能为空）");
        }
        long expectedVersion = rule.version();
        LogRuleEntity entity = toEntity(rule);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper query = QueryWrapper.create()
                .where(LOG_RULE_ENTITY.ID.eq(rule.id()))
                .and(LOG_RULE_ENTITY.TENANT_ID.eq(rule.tenantId()))
                .and(LOG_RULE_ENTITY.VERSION.eq(expectedVersion));
        try {
            int rows = mapper.updateByQuery(entity, false, query);
            return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
        } catch (DuplicateKeyException ex) {
            throw new NexoraException(
                    LogErrorCode.LOG_RULE_NAME_DUPLICATE, "已存在同名日志规则");
        }
    }

    @Override
    public List<LogRule> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_RULE_ENTITY)
                .where(LOG_RULE_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(LOG_RULE_ENTITY.ID.asc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream()
                .map(LogRuleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long count(long tenantId) {
        return mapper.selectCountByQuery(QueryWrapper.create()
                .from(LOG_RULE_ENTITY)
                .where(LOG_RULE_ENTITY.TENANT_ID.eq(tenantId)));
    }

    @Override
    public List<LogRule> findAllEnabled() {
        // ⚠️ 跨租户（唯一的调度路径）—— 评估任务用。
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_RULE_ENTITY)
                .where(LOG_RULE_ENTITY.ENABLED.eq(true))
                .orderBy(LOG_RULE_ENTITY.ID.asc());
        return mapper.selectListByQuery(query).stream()
                .map(LogRuleRepositoryImpl::toDomain)
                .toList();
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 聚合
     */
    private static LogRule toDomain(LogRuleEntity entity) {
        List<String> channels = entity.getChannels() == null
                ? List.of() : Arrays.asList(entity.getChannels());
        return LogRule.restore(
                entity.getId(), entity.getTenantId(), entity.getName(), entity.getSourceId(),
                ConditionKind.valueOf(entity.getConditionKind()), entity.getPattern(),
                entity.getWindowSeconds(), entity.getThreshold(),
                AlertSeverity.valueOf(entity.getSeverity()), entity.getSilenceMinutes(),
                channels, Boolean.TRUE.equals(entity.getEnabled()), entity.getVersion(),
                entity.getCreatedBy(), entity.getCreatedAt(), entity.getUpdatedBy(),
                entity.getUpdatedAt());
    }

    /**
     * 领域 → 实体。
     *
     * @param rule 聚合
     * @return 实体
     */
    private static LogRuleEntity toEntity(LogRule rule) {
        LogRuleEntity entity = new LogRuleEntity();
        entity.setId(rule.id());
        entity.setTenantId(rule.tenantId());
        entity.setName(rule.name());
        entity.setSourceId(rule.sourceId());
        entity.setConditionKind(rule.conditionKind().name());
        entity.setPattern(rule.pattern());
        entity.setWindowSeconds(rule.windowSeconds());
        entity.setThreshold(rule.threshold());
        entity.setSeverity(rule.severity().name());
        entity.setSilenceMinutes(rule.silenceMinutes());
        entity.setChannels(rule.channels().toArray(String[]::new));
        entity.setEnabled(rule.enabled());
        entity.setVersion(rule.version());
        entity.setCreatedBy(rule.createdBy());
        entity.setCreatedAt(rule.createdAt());
        entity.setUpdatedBy(rule.updatedBy());
        entity.setUpdatedAt(rule.updatedAt());
        return entity;
    }
}
