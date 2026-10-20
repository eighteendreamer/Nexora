package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.Coupon;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 优惠券仓储（{@code platform.billing_coupon} + 核销记录）。 */
public interface CouponStore {

    /**
     * 按 code 查。
     *
     * @param code 券码
     * @return 券
     */
    Optional<Coupon> findByCode(String code);

    /**
     * 券列表（平台级）。
     *
     * @return 列表
     */
    List<Coupon> findAll();

    /**
     * 插入。
     *
     * @param coupon 聚合
     * @return 带标识的聚合
     */
    Coupon insert(Coupon coupon);

    /**
     * 乐观锁更新（⚠️ 推进 {@code redeemedCount} 用它 —— 不是先查再写）。
     *
     * @param coupon 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Coupon> updateWithVersion(Coupon coupon);

    /**
     * 写一条核销记录（⚠️ {@code uk_billing_redemption} 挡「同券同账单」）。
     *
     * @param tenantId    租户
     * @param couponId    券
     * @param invoiceId   账单
     * @param amountMinor 折扣额
     * @param now         时间
     * @throws com.nexora.core.common.exception.NexoraException 已在该账单用过（409）
     */
    void insertRedemption(long tenantId, long couponId, long invoiceId, long amountMinor,
            Instant now);
}
