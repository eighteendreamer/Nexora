package com.nexora.audit.adapter.output.persistence;

import static com.nexora.audit.adapter.output.persistence.entity.table.AuditLogEntityTableDef.AUDIT_LOG_ENTITY;

import com.mybatisflex.core.paginate.Page;
import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.audit.adapter.output.persistence.entity.AuditLogEntity;
import com.nexora.audit.adapter.output.persistence.mapper.AuditLogMapper;
import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditAction;
import com.nexora.audit.domain.model.AuditDetail;
import com.nexora.audit.domain.model.AuditGroupCount;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.audit.domain.model.AuditResult;
import com.nexora.audit.domain.model.ClientIp;
import com.nexora.audit.domain.repository.AuditLogRepository;
import com.nexora.core.common.pagination.PageSlice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 审计记录仓储实现（MyBatis-Flex）。
 *
 * <p><strong>只有一个写方法 {@link #append}</strong>，与仓储接口的承诺一致。
 * 本类里刻意不出现任何 {@code update} / {@code delete} 调用——
 * 这条纪律靠「类里没有这些调用」而不是靠注释维持。
 *
 * <p><strong>分区表的两个具体代价</strong>（{@code 03-database-design.md} §3）：
 * <ol>
 *   <li>所有查询都必须带 {@code occurred_at} 范围，否则扫描<strong>全部分区</strong>。
 *       这里的每个方法都强制带时间条件，没有「不带时间查全部」的重载。</li>
 *   <li>{@code findById} 必须同时给 {@code occurred_at}：分区表主键是
 *       {@code (id, occurred_at)}，只给 {@code id} 要扫遍所有分区才能定位。</li>
 * </ol>
 *
 * <p><strong>跨租户查询只由 {@link AuditLogQuery#crossTenant()} 驱动</strong>：
 * 本实现不「猜」调用方的意图，也不提供隐式的「查全部」回退——
 * 一旦 {@code tenantId} 为 {@code null}，查询就是跨租户的，调用方必须已经过
 * {@code audit:platform:view} 校验。
 */
@Repository
public class AuditLogRepositoryImpl implements AuditLogRepository {

    /** 分组计数查询的列别名，与 {@link AuditGroupCountRow} 的字段名对应。 */
    private static final String ALIAS_GROUP_KEY = "group_key";

    private static final String ALIAS_GROUP_COUNT = "group_count";

    private final AuditLogMapper auditLogMapper;

    /**
     * 构造仓储实现。
     *
     * @param auditLogMapper 审计记录 Mapper
     */
    public AuditLogRepositoryImpl(AuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    public void append(AuditLog log) {
        AuditLogEntity entity = new AuditLogEntity();
        entity.setOccurredAt(log.occurredAt());
        entity.setTenantId(log.tenantId());
        entity.setActorType(log.actorType().name());
        entity.setOperatorId(log.operatorId());
        entity.setAction(log.action().value());
        entity.setResourceType(log.resourceType());
        entity.setResourceId(log.resourceId());
        entity.setResult(log.result().name());
        entity.setHighRisk(log.highRisk());
        entity.setDetail(detailText(log.detail()));
        entity.setTruncated(log.detail().truncated());
        entity.setRedacted(log.detail().redacted());
        entity.setClientIp(log.clientIp() == null ? null : log.clientIp().value());
        entity.setUserAgent(log.userAgent());
        entity.setTraceId(log.traceId());
        // **必须是 insertSelective**：created_at 由数据库 now() 填充（这是「落库时间」
        // 与 occurredAt「发生时间」分开的关键——前者是数据库节点的时钟）。
        // insert(entity) 会把 created_at = NULL 显式写进去，直接撞 NOT NULL
        auditLogMapper.insertSelective(entity);
    }

    @Override
    public Optional<AuditLog> findById(long tenantId, long id, Instant occurredAt) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(AUDIT_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(AUDIT_LOG_ENTITY.ID.eq(id))
                .and(AUDIT_LOG_ENTITY.OCCURRED_AT.eq(occurredAt));
        return Optional.ofNullable(auditLogMapper.selectOneByQuery(wrapper))
                .map(AuditLogRepositoryImpl::toDomain);
    }

    @Override
    public PageSlice<AuditLog> query(AuditLogQuery query) {
        Page<AuditLogEntity> page =
                auditLogMapper.paginate(query.pageNumber(), query.pageSize(), toWrapper(query));
        List<AuditLog> logs =
                page.getRecords().stream().map(AuditLogRepositoryImpl::toDomain).toList();
        return new PageSlice<>(logs, page.getTotalRow(), query.pageNumber(), query.pageSize());
    }

    @Override
    public long count(AuditLogQuery query) {
        // **计数不能带 ORDER BY**：MyBatis-Flex 的 selectCountByQuery 把查询列换成
        // COUNT(*) 后**保留 ORDER BY**，于是生成
        // `SELECT COUNT(*) ... ORDER BY occurred_at DESC, id DESC`。
        // PostgreSQL 把 `SELECT count(*)` 视为聚合查询（隐式单组），
        // ORDER BY 里的非聚合列直接报
        // 「column "audit_log.occurred_at" must appear in the GROUP BY clause
        //   or be used in an aggregate function」，统计接口整体 500。
        // 列表分页走 paginate，其计数路径（MapperUtil.optimizeCountQueryWrapper）
        // 会先剥掉 ORDER BY，所以列表页不受影响——这正是该缺陷只在统计接口暴露的原因。
        return auditLogMapper.selectCountByQuery(toConditionWrapper(query));
    }

    @Override
    public long countHighRisk(long tenantId, Instant from, Instant to) {
        QueryWrapper wrapper = scoped(tenantId, from, to)
                .and(AUDIT_LOG_ENTITY.HIGH_RISK.eq(Boolean.TRUE));
        return auditLogMapper.selectCountByQuery(wrapper);
    }

    @Override
    public List<AuditGroupCount> countByResult(long tenantId, Instant from, Instant to) {
        QueryWrapper wrapper = scoped(tenantId, from, to)
                .select(
                        AUDIT_LOG_ENTITY.RESULT.as(ALIAS_GROUP_KEY),
                        QueryMethods.count().as(ALIAS_GROUP_COUNT))
                .groupBy(AUDIT_LOG_ENTITY.RESULT)
                .orderBy(QueryMethods.count().desc());
        return toCounts(auditLogMapper.selectListByQueryAs(wrapper, AuditGroupCountRow.class));
    }

    @Override
    public List<AuditGroupCount> topActions(
            long tenantId, Instant from, Instant to, int limit) {
        QueryWrapper wrapper = scoped(tenantId, from, to)
                .select(
                        AUDIT_LOG_ENTITY.ACTION.as(ALIAS_GROUP_KEY),
                        QueryMethods.count().as(ALIAS_GROUP_COUNT))
                .groupBy(AUDIT_LOG_ENTITY.ACTION)
                .orderBy(QueryMethods.count().desc())
                .limit(limit);
        return toCounts(auditLogMapper.selectListByQueryAs(wrapper, AuditGroupCountRow.class));
    }

    @Override
    public List<AuditGroupCount> topOperators(
            long tenantId, Instant from, Instant to, int limit) {
        // 只统计 USER / AGENT：SYSTEM 与 ANONYMOUS 不是「操作人」，
        // 混进排行榜会让「谁操作最多」的答案变成一个占位符。
        // 用 actor_type 而不是「operator_id IS NOT NULL」表达同一件事，
        // 是因为库层约束 ck_audit_log_operator_required 已经保证了等价性
        // （actor_type = USER 时 operator_id 必然非空），
        // 而 actor_type 上有 CHECK 约束枚举，比空值判断更贴近领域语义
        QueryWrapper wrapper = scoped(tenantId, from, to)
                .and(AUDIT_LOG_ENTITY.ACTOR_TYPE.in(
                        ActorType.USER.name(), ActorType.AGENT.name()))
                .select(
                        AUDIT_LOG_ENTITY.OPERATOR_ID.as(ALIAS_GROUP_KEY),
                        QueryMethods.count().as(ALIAS_GROUP_COUNT))
                .groupBy(AUDIT_LOG_ENTITY.OPERATOR_ID)
                .orderBy(QueryMethods.count().desc())
                .limit(limit);
        return toCounts(auditLogMapper.selectListByQueryAs(wrapper, AuditGroupCountRow.class));
    }

    /**
     * 构造「租户 + 时间范围」这个所有查询都必须有的下界。
     *
     * <p>把它抽出来是为了让「忘了带租户」或「忘了带时间」无法在新增查询里发生——
     * 这两个遗漏都不会报错，只会静默扫全表 / 串租户。
     *
     * @param tenantId 租户标识
     * @param from     起始时间（含）
     * @param to       结束时间（不含）
     * @return 查询包装器
     */
    private static QueryWrapper scoped(long tenantId, Instant from, Instant to) {
        return QueryWrapper.create()
                .where(AUDIT_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(AUDIT_LOG_ENTITY.OCCURRED_AT.ge(from))
                .and(AUDIT_LOG_ENTITY.OCCURRED_AT.lt(to));
    }

    /**
     * 构造「条件」包装器：只有 WHERE，**没有 ORDER BY**。
     *
     * <p>计数与列表共用条件，但只有列表需要排序——见 {@link #count(AuditLogQuery)}：
     * 给计数带上 ORDER BY 会让 PostgreSQL 拒绝整条 SQL。
     *
     * @param query 查询条件
     * @return 查询包装器（未排序）
     */
    private static QueryWrapper toConditionWrapper(AuditLogQuery query) {
        QueryWrapper wrapper = QueryWrapper.create()
                .where(AUDIT_LOG_ENTITY.OCCURRED_AT.ge(query.from()))
                .and(AUDIT_LOG_ENTITY.OCCURRED_AT.lt(query.to()));

        if (query.tenantId() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.TENANT_ID.eq(query.tenantId()));
        }

        AuditLogQuery.Filter filter = query.filter();
        if (filter.operatorId() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.OPERATOR_ID.eq(filter.operatorId()));
        }
        if (filter.action() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.ACTION.eq(filter.action()));
        }
        if (filter.actionPrefix() != null) {
            // 前缀匹配必须用 likeLeft：MyBatis-Flex 的 likeRight 生成的是 LIKE '%x'
            // （左通配），用它做前缀过滤会静默返回空集——「登录日志」这类视角页
            // 会永远查不到记录，且不报任何错。likeLeft 才生成 LIKE 'x%'
            wrapper.and(AUDIT_LOG_ENTITY.ACTION.likeLeft(filter.actionPrefix()));
        }
        if (filter.resourceType() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.RESOURCE_TYPE.eq(filter.resourceType()));
        }
        if (filter.resourceId() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.RESOURCE_ID.eq(filter.resourceId()));
        }
        if (filter.result() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.RESULT.eq(filter.result().name()));
        }
        if (filter.highRisk() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.HIGH_RISK.eq(filter.highRisk()));
        }
        if (filter.actorType() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.ACTOR_TYPE.eq(filter.actorType().name()));
        }
        if (filter.traceId() != null) {
            wrapper.and(AUDIT_LOG_ENTITY.TRACE_ID.eq(filter.traceId()));
        }

        return wrapper;
    }

    /**
     * 构造「条件 + 排序」包装器，供列表分页使用。
     *
     * @param query 查询条件
     * @return 查询包装器（已排序）
     */
    private static QueryWrapper toWrapper(AuditLogQuery query) {
        QueryWrapper wrapper = toConditionWrapper(query);
        // id 参与排序是为了给同一毫秒内的多条记录一个稳定顺序：
        // 只按 occurred_at DESC 排，分页时同毫秒的记录在不同页里可能重复或遗漏
        wrapper.orderBy(AUDIT_LOG_ENTITY.OCCURRED_AT.desc(), AUDIT_LOG_ENTITY.ID.desc());
        return wrapper;
    }

    /**
     * 把分组计数行转成领域结果。
     *
     * @param rows 投影行
     * @return 分组计数
     */
    private static List<AuditGroupCount> toCounts(List<AuditGroupCountRow> rows) {
        return rows.stream()
                .map(row -> new AuditGroupCount(
                        row.getGroupKey(), row.getGroupCount() == null ? 0L : row.getGroupCount()))
                .toList();
    }

    /**
     * 说明文本的落库形态：空白归一为 {@code null}。
     *
     * <p>写空串而不是 {@code null} 会让「这条记录没有说明」出现两种表示
     * （{@code ''} 与 {@code NULL}），统计与界面判断都得处理两遍。
     */
    private static String detailText(AuditDetail detail) {
        return detail.blank() ? null : detail.text();
    }

    private static AuditLog toDomain(AuditLogEntity entity) {
        return new AuditLog(
                entity.getId(),
                entity.getOccurredAt(),
                entity.getCreatedAt(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                ActorType.valueOf(entity.getActorType()),
                entity.getOperatorId(),
                // 用 of 而不是 new：库层的 ck_audit_log_action_format 已经保证形态，
                // 万一有人手工改库写坏了 action，读侧归一为 unknown.invalid 让这一条仍可见，
                // 比让整个列表页 500 更符合「审计不能因为一条坏数据而整体不可读」
                AuditAction.of(entity.getAction()),
                entity.getResourceType(),
                entity.getResourceId(),
                AuditResult.valueOf(entity.getResult()),
                Boolean.TRUE.equals(entity.getHighRisk()),
                new AuditDetail(
                        entity.getDetail() == null ? "" : entity.getDetail(),
                        Boolean.TRUE.equals(entity.getTruncated()),
                        Boolean.TRUE.equals(entity.getRedacted())),
                ClientIp.parse(entity.getClientIp()).orElse(null),
                entity.getUserAgent(),
                entity.getTraceId());
    }
}
