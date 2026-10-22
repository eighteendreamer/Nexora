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
     * 按标识查并<strong>锁住这一行</strong>（{@code SELECT … FOR UPDATE}）。
     *
     * <h2>⚠️⚠️ 为什么需要「带锁的读」（2026-10-22 并发冒烟实测）</h2>
     * <p>退款创建是典型的 <strong>check-then-act</strong>：
     * 「已占用 + 本次 ≤ 已付」里的「已占用」是<strong>读出来</strong>的
     * （{@link #sumReservedByPayment}）。两个并发请求都读到同一个旧值 →
     * <strong>两笔都能通过校验</strong> → 实测在 9900 的支付上退出了 <strong>11882</strong>（120%）。
     *
     * <p>行锁把「读已占用 → 校验 → 插入」整段串行化：后到的事务会阻塞到前一个提交，
     * 重新读到的「已占用」就包含了前一笔 —— 校验因此有效。
     *
     * <p>⚠️ 锁必须加在<strong>被累计的那个父行</strong>（支付）上，而不是退款行上：
     * 累计的口径是「这笔支付一共退了多少」，串行化的对象也应该是支付。
     * <p>⚠️ 必须在<strong>同一个事务里</strong>加锁并读累计值，否则锁在语句结束就释放了。
     *
     * @param tenantId 租户
     * @param id       支付标识
     * @return 聚合（行已被本事务锁住）
     */
    Optional<Payment> lockById(long tenantId, long id);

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
