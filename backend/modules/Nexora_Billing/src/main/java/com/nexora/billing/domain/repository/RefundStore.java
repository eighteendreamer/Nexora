package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.Refund;
import java.util.List;
import java.util.Optional;

/**
 * 退款仓储（{@code platform.billing_refund}）。
 *
 * <h2>⚠️ {@link #sumSucceededByPayment} 是「累计校验」的<b>读侧</b></h2>
 * <p>{@code Refund.create} 的第三个参数（已退多少）就来自这里 ——
 * 单次不超不代表累计不超（{@code MEMORY.md} 3.6）。
 */
public interface RefundStore {

    /**
     * 插入。
     *
     * @param refund 聚合
     * @return 带标识的聚合
     */
    Refund insert(Refund refund);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Refund> findById(long tenantId, long id);

    /**
     * 某支付的退款记录（倒序）。
     *
     * @param tenantId  租户
     * @param paymentId 支付
     * @return 列表
     */
    List<Refund> findByPayment(long tenantId, long paymentId);

    /**
     * 某支付**已成功**退款的累计金额（最小货币单位）。
     *
     * @param tenantId  租户
     * @param paymentId 支付
     * @return 累计（没有 → 0）
     */
    long sumSucceededByPayment(long tenantId, long paymentId);

    /**
     * 乐观锁更新。
     *
     * @param refund 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Refund> updateWithVersion(Refund refund);
}
