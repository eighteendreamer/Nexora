package com.nexora.monitor.adapter.output.persistence;

import static com.nexora.monitor.adapter.output.persistence.entity.table.AlertEntityTableDef.ALERT_ENTITY;
import static com.nexora.monitor.adapter.output.persistence.entity.table.AlertRuleEntityTableDef.ALERT_RULE_ENTITY;

import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.monitor.adapter.output.persistence.entity.AlertEntity;
import com.nexora.monitor.adapter.output.persistence.mapper.AlertMapper;
import com.nexora.monitor.adapter.output.persistence.mapper.AlertRuleMapper;
import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import com.nexora.monitor.domain.repository.AlertRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 告警仓储实现（{@code observability.alert}）。
 *
 * <h2>⚠️ 本类是<u>唯一</u>一处跨表查询（{@code alert} join {@code alert_rule}）</h2>
 * <p>原因：{@code severity} 在<strong>规则</strong>表上，而列表要按它过滤。
 *
 * <p>⚠️ 处置：<strong>两步查询</strong>（先取该租户下该级别的规则 id，再按
 * {@code rule_id IN (...)} 过滤告警）而不是写 SQL JOIN ——
 * 理由有两条：
 * <ol>
 *   <li>JOIN 的结果要映射回 {@code Alert} 领域对象，而 {@code severity} 是
 *       <strong>规则</strong>的属性，混进告警实体只会让映射变模糊；</li>
 *   <li>⚠️ 本项目的 ORM <strong>表达不了「列与列比较」</strong>（{@code MEMORY.md} 2.8），
 *       原生 SQL 一旦写错方向很难发现 —— 两步查询用的是<strong>已有的、被守卫测试覆盖的</strong>
 *       单表条件。</li>
 * </ol>
 * <p>⚠️ 代价如实登记：规则数很多时 {@code IN} 列表会变大。第一阶段（单实例、规则数是
 * 十位数量级）可接受；<strong>规则数上千时应改为 JOIN 或物化</strong>。
 */
@Repository
public class AlertRepositoryImpl implements AlertRepository {

    /** 分组查询的列别名（与 {@link AlertStateCountRow} 的字段名对应）。 */
    private static final String ALIAS_STATE = "state";

    private static final String ALIAS_ALERT_COUNT = "alert_count";

    private final AlertMapper mapper;
    private final AlertRuleMapper ruleMapper;

    /**
     * 构造。
     *
     * @param mapper     告警 Mapper
     * @param ruleMapper 规则 Mapper（<strong>只用于把 {@code severity} 翻译成规则 id 集合</strong>）
     */
    public AlertRepositoryImpl(AlertMapper mapper, AlertRuleMapper ruleMapper) {
        this.mapper = mapper;
        this.ruleMapper = ruleMapper;
    }

    @Override
    public Optional<Alert> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_ENTITY)
                .where(ALERT_ENTITY.ID.eq(id))
                .and(ALERT_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(AlertRepositoryImpl::toDomain);
    }

    @Override
    public Optional<Alert> findByRuleAndSubject(long tenantId, long ruleId, String subjectKey) {
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_ENTITY)
                .where(ALERT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ALERT_ENTITY.RULE_ID.eq(ruleId))
                .and(ALERT_ENTITY.SUBJECT_KEY.eq(subjectKey));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(AlertRepositoryImpl::toDomain);
    }

    @Override
    public List<Alert> findPage(
            long tenantId, AlertState state, AlertSeverity severity, int offset, int limit) {
        QueryWrapper query = scoped(tenantId, state, severity);
        if (query == null) {
            // ⚠️ 该租户下**没有**这个级别的规则 → 结果必然是空集。
            //    返回空而不是「忽略 severity 过滤」—— 后者会把全部告警都列出来，
            //    而调用方以为自己在按级别过滤（**不报错**的越权式误读）。
            return List.of();
        }
        query.orderBy(ALERT_ENTITY.ID.desc()).limit(offset, limit);
        return mapper.selectListByQuery(query).stream()
                .map(AlertRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByTenant(long tenantId, AlertState state, AlertSeverity severity) {
        QueryWrapper query = scoped(tenantId, state, severity);
        return query == null ? 0L : mapper.selectCountByQuery(query);
    }

    @Override
    public Map<AlertState, Long> countByState(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .select(
                        ALERT_ENTITY.STATE.as(ALIAS_STATE),
                        QueryMethods.count().as(ALIAS_ALERT_COUNT))
                .from(ALERT_ENTITY)
                .where(ALERT_ENTITY.TENANT_ID.eq(tenantId))
                .groupBy(ALERT_ENTITY.STATE);
        List<AlertStateCountRow> rows = mapper.selectListByQueryAs(query, AlertStateCountRow.class);
        Map<AlertState, Long> counts = new EnumMap<>(AlertState.class);
        for (AlertStateCountRow row : rows) {
            if (row.getState() != null && row.getAlertCount() != null) {
                counts.put(AlertState.valueOf(row.getState()), row.getAlertCount());
            }
        }
        // ⚠️ 只包含**有数据**的状态 —— 调用方要自己补零
        //    （04 §3.2 的 alertCounts 是四个键，而库里可能一个 PENDING 都没有）。
        return counts;
    }

    @Override
    public Alert insert(Alert alert) {
        AlertEntity entity = toEntity(alert);
        mapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.9）。
        return toDomain(entity);
    }

    @Override
    public Optional<Alert> updateWithVersion(Alert alert) {
        if (alert.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带告警标识（id 不能为空）");
        }
        long expectedVersion = alert.version();
        AlertEntity entity = toEntity(alert);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper query = QueryWrapper.create()
                .where(ALERT_ENTITY.ID.eq(alert.id()))
                .and(ALERT_ENTITY.TENANT_ID.eq(alert.tenantId()))
                .and(ALERT_ENTITY.VERSION.eq(expectedVersion));
        // ⚠️ 三参数重载：WHERE 是**第三个参数**（javap 核对过）。
        // ⚠️ ignoreNulls = false：状态机推进时会把 firstBreachAt / startedAt / resolvedAt
        //    **置空**（例如 RESOLVED → PENDING 要清掉 startedAt），
        //    用 true 会让「置空」静默失效 → 库层 ck_alert_state_shape 立刻拒掉。
        int rows = mapper.updateByQuery(entity, false, query);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    /**
     * 构造「租户 + 可选状态 + 可选级别」的条件。
     *
     * @param tenantId 租户标识
     * @param state    状态，可为 {@code null}
     * @param severity 级别，可为 {@code null}
     * @return 条件；⚠️ <strong>该租户下没有这个级别的规则时返回 {@code null}</strong>
     *     （调用方必须把它当成「空集」，而不是「不过滤」）
     */
    private QueryWrapper scoped(long tenantId, AlertState state, AlertSeverity severity) {
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_ENTITY)
                .where(ALERT_ENTITY.TENANT_ID.eq(tenantId));
        if (state != null) {
            query.and(ALERT_ENTITY.STATE.eq(state.name()));
        }
        if (severity != null) {
            List<Long> ruleIds = ruleMapper
                    .selectListByQuery(QueryWrapper.create()
                            .select(ALERT_RULE_ENTITY.ID)
                            .from(ALERT_RULE_ENTITY)
                            .where(ALERT_RULE_ENTITY.TENANT_ID.eq(tenantId))
                            .and(ALERT_RULE_ENTITY.SEVERITY.eq(severity.name())))
                    .stream()
                    .map(rule -> rule.getId())
                    .toList();
            if (ruleIds.isEmpty()) {
                return null;
            }
            query.and(ALERT_ENTITY.RULE_ID.in(ruleIds.toArray()));
        }
        return query;
    }

    /**
     * 领域 → 实体。
     *
     * @param alert 告警
     * @return 实体
     */
    private static AlertEntity toEntity(Alert alert) {
        AlertEntity entity = new AlertEntity();
        entity.setId(alert.id());
        entity.setTenantId(alert.tenantId());
        entity.setRuleId(alert.ruleId());
        entity.setSubjectKey(alert.subjectKey());
        entity.setState(alert.state().name());
        entity.setConsecutiveBreaches(alert.consecutiveBreaches());
        entity.setFirstBreachAt(alert.firstBreachAt());
        entity.setStartedAt(alert.startedAt());
        entity.setResolvedAt(alert.resolvedAt());
        entity.setSilencedUntil(alert.silencedUntil());
        entity.setNotifiedAt(alert.notifiedAt());
        entity.setAcknowledgedAt(alert.acknowledgedAt());
        entity.setAcknowledgedBy(alert.acknowledgedBy());
        entity.setVersion(alert.version());
        entity.setCreatedAt(alert.createdAt());
        entity.setUpdatedAt(alert.updatedAt());
        return entity;
    }

    /**
     * 实体 → 领域（走 {@code Alert.restore(...)}，<strong>逐条重跑不变式</strong> ——
     * 其中包含「状态 ⇔ 时间戳」的一致性校验）。
     *
     * @param entity 实体
     * @return 告警
     */
    private static Alert toDomain(AlertEntity entity) {
        return Alert.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getRuleId(),
                entity.getSubjectKey(),
                AlertState.valueOf(entity.getState()),
                entity.getConsecutiveBreaches() == null ? 0 : entity.getConsecutiveBreaches(),
                entity.getFirstBreachAt(),
                entity.getStartedAt(),
                entity.getResolvedAt(),
                entity.getSilencedUntil(),
                entity.getNotifiedAt(),
                entity.getAcknowledgedAt(),
                entity.getAcknowledgedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }
}
