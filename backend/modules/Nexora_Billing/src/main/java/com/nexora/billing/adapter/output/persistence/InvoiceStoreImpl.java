package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingInvoiceEntityTableDef.BILLING_INVOICE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingInvoiceEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingInvoiceMapper;
import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceLine;
import com.nexora.billing.domain.model.InvoiceStatus;
import com.nexora.billing.domain.repository.InvoiceStore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** 账单仓储实现（{@code platform.billing_invoice}）。 */
@Repository
public class InvoiceStoreImpl implements InvoiceStore {

    private final BillingInvoiceMapper mapper;

    private final BillingJson json;

    /**
     * 构造。
     *
     * @param mapper     账单 Mapper
     * @param jsonMapper JSON 映射器（明细 jsonb）
     */
    public InvoiceStoreImpl(BillingInvoiceMapper mapper, JsonMapper jsonMapper) {
        this.mapper = mapper;
        this.json = new BillingJson(jsonMapper);
    }

    @Override
    public Invoice insert(Invoice invoice) {
        BillingInvoiceEntity entity = toEntity(invoice);
        // ⚠️ 同订阅同周期重复会抛 DuplicateKeyException —— 由**应用层**接住并返回已有那张
        //    （01 D2108：重复出账不是错误，是幂等）。
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<Invoice> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_INVOICE_ENTITY)
                .where(BILLING_INVOICE_ENTITY.ID.eq(id))
                .and(BILLING_INVOICE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<Invoice> findByPeriod(long tenantId, long subscriptionId, Instant periodStart) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_INVOICE_ENTITY)
                .where(BILLING_INVOICE_ENTITY.TENANT_ID.eq(tenantId))
                .and(BILLING_INVOICE_ENTITY.SUBSCRIPTION_ID.eq(subscriptionId))
                .and(BILLING_INVOICE_ENTITY.PERIOD_START.eq(periodStart));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<Invoice> findPage(long tenantId, InvoiceStatus status, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_INVOICE_ENTITY)
                .where(BILLING_INVOICE_ENTITY.TENANT_ID.eq(tenantId));
        if (status != null) {
            query.and(BILLING_INVOICE_ENTITY.STATUS.eq(status.name()));
        }
        query.orderBy(BILLING_INVOICE_ENTITY.CREATED_AT.desc())
                .orderBy(BILLING_INVOICE_ENTITY.ID.desc())
                .limit(Math.max(0, offset), Math.max(1, limit));
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, InvoiceStatus status) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_INVOICE_ENTITY)
                .where(BILLING_INVOICE_ENTITY.TENANT_ID.eq(tenantId));
        if (status != null) {
            query.and(BILLING_INVOICE_ENTITY.STATUS.eq(status.name()));
        }
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<Invoice> updateWithVersion(Invoice invoice) {
        if (invoice.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带账单标识（id 不能为空）");
        }
        long expected = invoice.version();
        BillingInvoiceEntity entity = toEntity(invoice);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_INVOICE_ENTITY.ID.eq(invoice.id()))
                .and(BILLING_INVOICE_ENTITY.TENANT_ID.eq(invoice.tenantId()))
                .and(BILLING_INVOICE_ENTITY.VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    private BillingInvoiceEntity toEntity(Invoice invoice) {
        BillingInvoiceEntity entity = new BillingInvoiceEntity();
        entity.setId(invoice.id());
        entity.setTenantId(invoice.tenantId());
        entity.setSubscriptionId(invoice.subscriptionId());
        entity.setPeriodStart(invoice.periodStart());
        entity.setPeriodEnd(invoice.periodEnd());
        entity.setCurrency(invoice.subtotal().currency());
        entity.setSubtotalMinor(invoice.subtotal().amountMinor());
        entity.setDiscountMinor(invoice.discount().amountMinor());
        entity.setTotalMinor(invoice.total().amountMinor());
        entity.setLines(json.write(invoice.lines(), "lines"));
        entity.setCouponId(invoice.couponId());
        entity.setStatus(invoice.status().name());
        entity.setDueAt(invoice.dueAt());
        entity.setPaidAt(invoice.paidAt());
        entity.setVoidedAt(invoice.voidedAt());
        entity.setVersion(invoice.version());
        entity.setCreatedAt(invoice.createdAt());
        entity.setUpdatedAt(invoice.updatedAt());
        return entity;
    }

    private Invoice toDomain(BillingInvoiceEntity entity) {
        List<InvoiceLine> lines = json.readList(entity.getLines(), InvoiceLine.class, "lines");
        return Invoice.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getSubscriptionId(),
                entity.getPeriodStart(),
                entity.getPeriodEnd(),
                entity.getCurrency(),
                entity.getSubtotalMinor(),
                entity.getDiscountMinor(),
                entity.getTotalMinor(),
                lines,
                entity.getCouponId(),
                InvoiceStatus.valueOf(entity.getStatus()),
                entity.getDueAt(),
                entity.getPaidAt(),
                entity.getVoidedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
