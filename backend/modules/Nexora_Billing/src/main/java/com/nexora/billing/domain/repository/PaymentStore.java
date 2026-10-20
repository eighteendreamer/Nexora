package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.Payment;
import java.util.List;
import java.util.Optional;

/**
 * 支付仓储（{@code platform.billing_payment}）。
 *
 * <h2>⚠️⚠️ 幂等靠库层唯一索引</h2>
 * <p>{@code uk_billing_payment_external (provider, external_id)} —— {@link #insert} 把
 * {@code DuplicateKeyException} 翻成 409 {@code PAYMENT_DUPLICATE}。
 */
public interface PaymentStore {

    /**
     * 插入。
     *
     * @param payment 聚合
     * @return 带标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 外部 id 重复（409）
     */
    Payment insert(Payment payment);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Payment> findById(long tenantId, long id);

    /**
     * 某账单的支付尝试（倒序）。
     *
     * @param tenantId  租户
     * @param invoiceId 账单
     * @return 列表
     */
    List<Payment> findByInvoice(long tenantId, long invoiceId);

    /**
     * 某账单**已成功**的支付（「这张账单收到钱了吗」）。
     *
     * @param tenantId  租户
     * @param invoiceId 账单
     * @return 支付
     */
    Optional<Payment> findSucceededByInvoice(long tenantId, long invoiceId);

    /**
     * 乐观锁更新。
     *
     * @param payment 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Payment> updateWithVersion(Payment payment);
}
