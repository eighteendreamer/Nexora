package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingRefundEntityTableDef.BILLING_REFUND_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingRefundEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingRefundMapper;
import com.nexora.billing.domain.model.Refund;
import com.nexora.billing.domain.model.RefundStatus;
import com.nexora.billing.domain.repository.RefundStore;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 退款仓储实现。
 *
 * <h2>⚠️ 累计金额在<b>应用内存</b>里加，不在 SQL 里 SUM</h2>
 * <p>一笔支付的退款记录是**个位数**（部分退款很少超过 3 次）。用 SQL 聚合需要
 * {@code COALESCE(SUM(...))} 的原生写法，而它的返回类型/空值语义要多一层核对 ——
 * 为个位数记录引入这种复杂度不划算。⚠️ 若将来一笔支付有上千条退款，这里要改成聚合查询。
 */
@Repository
public class RefundStoreImpl implements RefundStore {

    private final BillingRefundMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 退款 Mapper
     */
    public RefundStoreImpl(BillingRefundMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Refund insert(Refund refund) {
        BillingRefundEntity entity = toEntity(refund);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<Refund> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_REFUND_ENTITY)
                .where(BILLING_REFUND_ENTITY.ID.eq(id))
                .and(BILLING_REFUND_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<Refund> findByPayment(long tenantId, long paymentId) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_REFUND_ENTITY)
                .where(BILLING_REFUND_ENTITY.TENANT_ID.eq(tenantId))
                .and(BILLING_REFUND_ENTITY.PAYMENT_ID.eq(paymentId))
                .orderBy(BILLING_REFUND_ENTITY.CREATED_AT.desc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long sumSucceededByPayment(long tenantId, long paymentId) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_REFUND_ENTITY)
                .where(BILLING_REFUND_ENTITY.TENANT_ID.eq(tenantId))
                .and(BILLING_REFUND_ENTITY.PAYMENT_ID.eq(paymentId))
                .and(BILLING_REFUND_ENTITY.STATUS.eq(RefundStatus.SUCCEEDED.name()));
        long sum = 0L;
        for (BillingRefundEntity entity : mapper.selectListByQuery(query)) {
            sum = Math.addExact(sum, entity.getAmountMinor());
        }
        return sum;
    }

    @Override
    public Optional<Refund> updateWithVersion(Refund refund) {
        if (refund.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带退款标识（id 不能为空）");
        }
        long expected = refund.version();
        BillingRefundEntity entity = toEntity(refund);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_REFUND_ENTITY.ID.eq(refund.id()))
                .and(BILLING_REFUND_ENTITY.TENANT_ID.eq(refund.tenantId()))
                .and(BILLING_REFUND_ENTITY.VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    private BillingRefundEntity toEntity(Refund refund) {
        BillingRefundEntity entity = new BillingRefundEntity();
        entity.setId(refund.id());
        entity.setTenantId(refund.tenantId());
        entity.setPaymentId(refund.paymentId());
        entity.setAmountMinor(refund.amount().amountMinor());
        entity.setCurrency(refund.amount().currency());
        entity.setStatus(refund.status().name());
        entity.setReason(refund.reason());
        entity.setConfirmedAt(refund.confirmedAt());
        entity.setFailedReason(refund.failedReason());
        entity.setVersion(refund.version());
        entity.setCreatedAt(refund.createdAt());
        entity.setUpdatedAt(refund.updatedAt());
        return entity;
    }

    private Refund toDomain(BillingRefundEntity entity) {
        return Refund.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getPaymentId(),
                entity.getCurrency(),
                entity.getAmountMinor(),
                RefundStatus.valueOf(entity.getStatus()),
                entity.getReason(),
                entity.getConfirmedAt(),
                entity.getFailedReason(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
