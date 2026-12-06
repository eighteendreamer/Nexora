package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.service.MoneyMath;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 优惠券聚合（{@code 02} §7.2 —— 固定额 / 百分比 + 有效期 + 总量）。
 *
 * <h2>⚠️ 百分比用<b>万分比整数</b></h2>
 * <p>{@code PERCENT} 的 {@code value} 是万分比（{@code 1000} = 10.00%）——
 * 与 {@link PercentBp} 同族理由：小数会漂移。
 *
 * <h2>⚠️ {@code redeemedCount} 用乐观锁推进</h2>
 * <p>「已兑 N 张」与「上限 M 张」的竞争不能靠先查后写（两个并发请求都会看到 N &lt; M）。
 * 本类只做<b>判断</b>，真正的并发闸门是仓储的乐观锁 + 库层唯一索引（核销记录）。
 */
public final class Coupon {

    /** 编码正则（与库层 CHECK 同源）。 */
    private static final java.util.regex.Pattern CODE =
            java.util.regex.Pattern.compile("^[A-Za-z0-9-]{2,32}$");

    private final Long id;
    private final String code;
    private final DiscountType discountType;
    private final long discountValue;
    private final Long maxDiscountMinor;
    private final Instant validFrom;
    private final Instant validTo;
    private final Integer maxRedemptions;
    private final int redeemedCount;
    private final boolean enabled;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Coupon(
            Long id,
            String code,
            DiscountType discountType,
            long discountValue,
            Long maxDiscountMinor,
            Instant validFrom,
            Instant validTo,
            Integer maxRedemptions,
            int redeemedCount,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.code = code;
        this.discountType = discountType;
        this.discountValue = discountValue;
        this.maxDiscountMinor = maxDiscountMinor;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.maxRedemptions = maxRedemptions;
        this.redeemedCount = redeemedCount;
        this.enabled = enabled;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建优惠券。
     *
     * @param code               编码
     * @param discountType       类型
     * @param discountValue      值（FIXED = 最小单位；PERCENT = 万分比）
     * @param maxDiscountMinor   百分比封顶（可空）
     * @param validFrom          生效
     * @param validTo            失效
     * @param maxRedemptions     总量上限（可空 = 不限）
     * @param now                时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Coupon create(
            String code,
            DiscountType discountType,
            long discountValue,
            Long maxDiscountMinor,
            Instant validFrom,
            Instant validTo,
            Integer maxRedemptions,
            Instant now) {
        if (code == null || !CODE.matcher(code.trim()).matches()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_COUPON_NOT_FOUND,
                    "券码只能是 2–32 位字母数字与短横线，实际：" + code);
        }
        if (discountType == null) {
            throw new NexoraException(BillingErrorCode.BILLING_AMOUNT_INVALID, "必须指定折扣类型");
        }
        if (discountValue <= 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "折扣值必须大于 0：" + discountValue);
        }
        if (discountType == DiscountType.PERCENT && discountValue > PercentBp.FULL) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "百分比折扣是万分比，必须在 1–10000 之间：" + discountValue);
        }
        if (validFrom == null || validTo == null || !validTo.isAfter(validFrom)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "失效时间必须晚于生效时间");
        }
        if (maxRedemptions != null && maxRedemptions <= 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "总量上限必须大于 0（或留空 = 不限）");
        }
        return new Coupon(
                null, code.trim(), discountType, discountValue, maxDiscountMinor, validFrom,
                validTo, maxRedemptions, 0, true, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id               标识
     * @param code             编码
     * @param discountType     类型
     * @param discountValue    值
     * @param maxDiscountMinor 封顶（可空）
     * @param validFrom        生效
     * @param validTo          失效
     * @param maxRedemptions   总量（可空）
     * @param redeemedCount    已兑
     * @param enabled          启用态
     * @param version          版本
     * @param createdAt        创建
     * @param updatedAt        更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Coupon restore(
            Long id,
            String code,
            DiscountType discountType,
            long discountValue,
            Long maxDiscountMinor,
            Instant validFrom,
            Instant validTo,
            Integer maxRedemptions,
            int redeemedCount,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Coupon(
                id, code, discountType, discountValue, maxDiscountMinor, validFrom, validTo,
                maxRedemptions, redeemedCount, enabled, version, createdAt, updatedAt);
    }

    /**
     * 要求可用（有效期 + 未发完 + 启用）。
     *
     * @param now 时间
     * @throws NexoraException 过期 / 发完 / 停用（409）
     */
    public void requireRedeemable(Instant now) {
        if (!enabled) {
            throw new NexoraException(BillingErrorCode.BILLING_COUPON_EXPIRED, "优惠券已停用");
        }
        if (now.isBefore(validFrom) || !now.isBefore(validTo)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_COUPON_EXPIRED, "优惠券不在有效期内");
        }
        if (maxRedemptions != null && redeemedCount >= maxRedemptions) {
            throw new NexoraException(BillingErrorCode.BILLING_COUPON_EXHAUSTED, "优惠券已发完");
        }
    }

    /**
     * 算出这张券在小计上的折扣额（⚠️ 唯一算法在 {@link MoneyMath}）。
     *
     * @param subtotal 小计
     * @param now      时间
     * @return 折扣额（`[0, subtotal]`）
     * @throws NexoraException 不可用（409）/ 币种不一致（400）
     */
    public Money discountFor(Money subtotal, Instant now) {
        requireRedeemable(now);
        if (discountType == DiscountType.PERCENT) {
            Money cap = maxDiscountMinor == null
                    ? null
                    : Money.of(maxDiscountMinor, subtotal.currency());
            return MoneyMath.percentDiscount(subtotal, PercentBp.of((int) discountValue), cap);
        }
        return MoneyMath.fixedDiscount(
                subtotal, Money.of(discountValue, subtotal.currency()));
    }

    /**
     * 核销一次（校验可用性后将 {@code redeemedCount} 加 1）。
     *
     * @param now 时间
     * @return 更新后的聚合
     */
    public Coupon redeem(Instant now) {
        requireRedeemable(now);
        return new Coupon(
                id,
                code,
                discountType,
                discountValue,
                maxDiscountMinor,
                validFrom,
                validTo,
                maxRedemptions,
                redeemedCount + 1,
                enabled,
                version,
                createdAt,
                now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 编码 */
    public String code() {
        return code;
    }

    /** @return 类型 */
    public DiscountType discountType() {
        return discountType;
    }

    /** @return 折扣值 */
    public long discountValue() {
        return discountValue;
    }

    /** @return 封顶（可空） */
    public Long maxDiscountMinor() {
        return maxDiscountMinor;
    }

    /** @return 生效时间 */
    public Instant validFrom() {
        return validFrom;
    }

    /** @return 失效时间 */
    public Instant validTo() {
        return validTo;
    }

    /** @return 总量上限（可空） */
    public Integer maxRedemptions() {
        return maxRedemptions;
    }

    /** @return 已兑数 */
    public int redeemedCount() {
        return redeemedCount;
    }

    /** @return 启用态 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
