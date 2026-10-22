package com.nexora.billing.adapter.output.persistence;

import static com.nexora.billing.adapter.output.persistence.entity.table.BillingPaymentEntityTableDef.BILLING_PAYMENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.billing.adapter.output.persistence.entity.BillingPaymentEntity;
import com.nexora.billing.adapter.output.persistence.mapper.BillingPaymentMapper;
import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.PaymentStatus;
import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 支付仓储实现。
 *
 * <h2>⚠️ 幂等键的 409 只有一处翻译</h2>
 * <p>{@code uk_billing_payment_external} 命中 → 409 {@code PAYMENT_DUPLICATE}。
 */
@Repository
public class PaymentStoreImpl implements PaymentStore {

    private final BillingPaymentMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 支付 Mapper
     */
    public PaymentStoreImpl(BillingPaymentMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Payment insert(Payment payment) {
        BillingPaymentEntity entity = toEntity(payment);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PAYMENT_DUPLICATE,
                    "该渠道的这个外部流水号已存在：" + payment.externalId());
        }
        return toDomain(entity);
    }

    @Override
    public Optional<Payment> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PAYMENT_ENTITY)
                .where(BILLING_PAYMENT_ENTITY.ID.eq(id))
                .and(BILLING_PAYMENT_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<Payment> lockById(long tenantId, long id) {
        // ⚠️ `forUpdate()` 与 M06 的 `countActiveOwnersForUpdate` 同一手法：
        //    把「读 → 校验 → 写」串行化在**被累计的那一行**上。
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PAYMENT_ENTITY)
                .where(BILLING_PAYMENT_ENTITY.ID.eq(id))
                .and(BILLING_PAYMENT_ENTITY.TENANT_ID.eq(tenantId))
                .forUpdate();
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<Payment> findByInvoice(long tenantId, long invoiceId) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PAYMENT_ENTITY)
                .where(BILLING_PAYMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(BILLING_PAYMENT_ENTITY.INVOICE_ID.eq(invoiceId))
                .orderBy(BILLING_PAYMENT_ENTITY.CREATED_AT.desc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public Optional<Payment> findSucceededByInvoice(long tenantId, long invoiceId) {
        QueryWrapper query = QueryWrapper.create()
                .from(BILLING_PAYMENT_ENTITY)
                .where(BILLING_PAYMENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(BILLING_PAYMENT_ENTITY.INVOICE_ID.eq(invoiceId))
                .and(BILLING_PAYMENT_ENTITY.STATUS.eq(PaymentStatus.SUCCEEDED.name()));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public Optional<Payment> updateWithVersion(Payment payment) {
        if (payment.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带支付标识（id 不能为空）");
        }
        long expected = payment.version();
        BillingPaymentEntity entity = toEntity(payment);
        entity.setVersion(expected + 1);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(BILLING_PAYMENT_ENTITY.ID.eq(payment.id()))
                .and(BILLING_PAYMENT_ENTITY.TENANT_ID.eq(payment.tenantId()))
                .and(BILLING_PAYMENT_ENTITY.VERSION.eq(expected));
        if (mapper.updateByQuery(entity, false, wrapper) == 0) {
            return Optional.empty();
        }
        return Optional.of(toDomain(entity));
    }

    private BillingPaymentEntity toEntity(Payment payment) {
        BillingPaymentEntity entity = new BillingPaymentEntity();
        entity.setId(payment.id());
        entity.setTenantId(payment.tenantId());
        entity.setInvoiceId(payment.invoiceId());
        entity.setProvider(payment.provider().name());
        entity.setExternalId(payment.externalId());
        entity.setAmountMinor(payment.amount().amountMinor());
        entity.setCurrency(payment.amount().currency());
        entity.setStatus(payment.status().name());
        entity.setConfirmedAt(payment.confirmedAt());
        entity.setFailedReason(payment.failedReason());
        entity.setVersion(payment.version());
        entity.setCreatedAt(payment.createdAt());
        entity.setUpdatedAt(payment.updatedAt());
        return entity;
    }

    private Payment toDomain(BillingPaymentEntity entity) {
        return Payment.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getInvoiceId(),
                ProviderCode.valueOf(entity.getProvider()),
                entity.getExternalId(),
                entity.getCurrency(),
                entity.getAmountMinor(),
                PaymentStatus.valueOf(entity.getStatus()),
                entity.getConfirmedAt(),
                entity.getFailedReason(),
                entity.getVersion() == null ? 0L : entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}
