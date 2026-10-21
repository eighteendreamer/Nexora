package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingUsageRecordEntityTableDef.BILLING_USAGE_RECORD_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingUsageRecordEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingUsageRecordMapper;
import com.nexora.billing.domain.model.UsageRecord;
import com.nexora.billing.domain.repository.UsageRecordStore;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 用量仓储实现（append-only）。
 *
 * <p>⚠️ 只有 {@code insert} 与一个<b>有界</b>的查询 —— 用量表是全模块唯一会
 * 「只增不减、量级随时间线性增长」的表。查询必须带 {@code limit}，
 * 否则前端一打开就是全表扫描（{@code 03} §7.2 的 {@code idx_billing_usage_tenant_time}
 * 只有在 {@code (tenant_id, occurred_at DESC)} 前缀下才生效）。
 */
@Repository
public class UsageRecordStoreImpl implements UsageRecordStore {

    private final BillingUsageRecordMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 用量 Mapper
     */
    public UsageRecordStoreImpl(BillingUsageRecordMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public UsageRecord insert(UsageRecord record) {
        BillingUsageRecordEntity entity = new BillingUsageRecordEntity();
        entity.setTenantId(record.tenantId());
        entity.setMetric(record.metric());
        entity.setQuantity(record.quantity());
        entity.setOccurredAt(record.occurredAt());
        // ⚠️ 必须显式赋值：库里的 `created_at DEFAULT now()` **只在列被省略时**生效，
        //    而 ORM 会把「字段为 null 的列」以显式 NULL 写进 INSERT →
        //    直接撞 NOT NULL（实测报错：null value in column "created_at"）。
        //    ⚠️ 这里是**入库时间**，与 occurredAt（业务发生时间）是两个概念 —— 别复用。
        entity.setCreatedAt(Instant.now());
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public List<UsageRecord> findRecent(
            long tenantId, String metric, Instant from, Instant to, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_USAGE_RECORD_ENTITY)
                .where(BILLING_USAGE_RECORD_ENTITY.TENANT_ID.eq(tenantId));
        if (metric != null && !metric.isBlank()) {
            query.and(BILLING_USAGE_RECORD_ENTITY.METRIC.eq(metric.trim()));
        }
        if (from != null) {
            query.and(BILLING_USAGE_RECORD_ENTITY.OCCURRED_AT.ge(from));
        }
        if (to != null) {
            query.and(BILLING_USAGE_RECORD_ENTITY.OCCURRED_AT.lt(to));
        }
        query.orderBy(BILLING_USAGE_RECORD_ENTITY.OCCURRED_AT.desc())
                .limit(Math.max(1, limit));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    private UsageRecord toDomain(BillingUsageRecordEntity entity) {
        return new UsageRecord(
                entity.getId(),
                entity.getTenantId() == null ? 0L : entity.getTenantId(),
                entity.getMetric(),
                entity.getQuantity() == null ? 0L : entity.getQuantity(),
                entity.getOccurredAt());
    }
}
