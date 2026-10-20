package com.nexora.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 商品 / 套餐 / 优惠券 / 用量（{@code 09} 的 2135–2141）。
 *
 * <h2>⚠️ 2141 是反射守卫</h2>
 * <p>「价格建后不可改」靠的是 <b>{@code Plan} 上没有 {@code changePrice}</b> 这个方法 ——
 * 形状保证比「服务层记得别调」可靠（{@code MEMORY.md} 1.8④）。
 */
@DisplayName("Product / Plan / Coupon / UsageRecord：价格锁定 / 券可用性 / 用量形状")
class CatalogTest {

    private static final Instant NOW = Instant.parse("2026-10-20T00:00:00Z");

    private static final Instant LATER = Instant.parse("2026-11-20T00:00:00Z");

    private static Plan plan(int trialDays) {
        return Plan.create(
                1L, "pro-month", "专业版月付", null, 9900L, "CNY", BillingPeriod.MONTH,
                trialDays, 30, NOW);
    }

    private static Coupon percentCoupon(long bp, Long cap, Integer maxRedemptions, int redeemed) {
        return Coupon.restore(
                1L, "LAUNCH10", DiscountType.PERCENT, bp, cap, NOW, LATER,
                maxRedemptions, redeemed, true, 0L, NOW, NOW);
    }

    @Test
    @DisplayName("⚠️ 2141 反射断言：Plan <b>没有</b>改价 / 改币种 / 改周期的方法")
    void 套餐价格不可改() {
        String[] forbidden = {
            "changePrice", "changeCurrency", "changePeriod", "setPrice", "setCurrency",
            "setPeriod", "changeTrialDays"
        };
        for (String name : forbidden) {
            assertThat(Arrays.stream(Plan.class.getDeclaredMethods()).map(Method::getName))
                    .as("Plan 不应有 %s —— 调价请新建套餐", name)
                    .doesNotContain(name);
        }
    }

    @Test
    @DisplayName("套餐：改名 / 停用可以（它们不改变收多少钱）")
    void 套餐可改名与停用() {
        Plan renamed = plan(14).rename("专业版（月付）", "含 10 席位", NOW);
        assertThat(renamed.name()).isEqualTo("专业版（月付）");
        assertThat(renamed.price().amountMinor()).as("价格没变").isEqualTo(9900L);
        assertThat(renamed.setEnabled(false, NOW).enabled()).isFalse();
    }

    @Test
    @DisplayName("⚠️ 套餐停用 → 不能订阅（409 PLAN_DISABLED）")
    void 停用套餐不可订阅() {
        Plan disabled = plan(0).setEnabled(false, NOW);
        assertThatThrownBy(disabled::requireSubscribable)
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_PLAN_DISABLED));
    }

    @Test
    @DisplayName("试用天数超配置上限 → 400（配置只能收紧）")
    void 试用天数夹取() {
        assertThat(plan(30).trialDays()).isEqualTo(30);
        assertThatThrownBy(() -> plan(31))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
    }

    @Test
    @DisplayName("商品：code 必须小写字母开头；停用幂等")
    void 商品形状() {
        assertThat(Product.create("pro", "专业版", null, NOW).code()).isEqualTo("pro");
        assertThatThrownBy(() -> Product.create("Pro", "x", null, NOW))
                .isInstanceOf(NexoraException.class);
        Product disabled = Product.create("pro", "专业版", null, NOW).setEnabled(false, NOW);
        assertThat(disabled.setEnabled(false, LATER).updatedAt())
                .as("已停用时再停用 → 返回自身，不推进 updatedAt")
                .isEqualTo(disabled.updatedAt());
    }

    @Test
    @DisplayName("⚠️ 2135 券过期 → 409 COUPON_EXPIRED")
    void 券过期() {
        Coupon coupon = percentCoupon(1000, null, null, 0);
        assertThatThrownBy(() -> coupon.discountFor(Money.of(9900, "CNY"), LATER))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_COUPON_EXPIRED));
    }

    @Test
    @DisplayName("⚠️ 2136 券已发完 → 409 COUPON_EXHAUSTED")
    void 券发完() {
        Coupon exhausted = percentCoupon(1000, null, 5, 5);
        assertThatThrownBy(() -> exhausted.discountFor(Money.of(9900, "CNY"), NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_COUPON_EXHAUSTED));
        assertThat(percentCoupon(1000, null, 5, 4).discountFor(Money.of(9900, "CNY"), NOW)
                        .amountMinor())
                .as("还剩 1 张 → 可用")
                .isEqualTo(990L);
    }

    @Test
    @DisplayName("⚠️ 2138 券百分比 10001（超 100%）→ 400")
    void 券百分比越界() {
        assertThatThrownBy(() -> Coupon.create(
                        "BAD", DiscountType.PERCENT, 10_001L, null, NOW, LATER, null, NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
    }

    @Test
    @DisplayName("券：百分比封顶生效；固定额夹到小计")
    void 券折扣计算() {
        assertThat(percentCoupon(1000, 500L, null, 0)
                        .discountFor(Money.of(9900, "CNY"), NOW).amountMinor())
                .as("10% = 990，但封顶 500")
                .isEqualTo(500L);
        Coupon fixed = Coupon.restore(
                2L, "MINUS100", DiscountType.FIXED, 100L, null, NOW, LATER, null, 0, true, 0L,
                NOW, NOW);
        assertThat(fixed.discountFor(Money.of(50, "CNY"), NOW).amountMinor())
                .as("固定 100 但小计只有 50 → 夹到 50")
                .isEqualTo(50L);
    }

    @Test
    @DisplayName("用量：指标名形状 / 数量 > 0 / 发生时间必填")
    void 用量形状() {
        assertThat(UsageRecord.create(7L, "api.calls", 100L, NOW).metric()).isEqualTo("api.calls");
        assertThatThrownBy(() -> UsageRecord.create(7L, "API.Calls", 1L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> UsageRecord.create(7L, "api.calls", 0L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> UsageRecord.create(7L, "api.calls", 1L, null))
                .isInstanceOf(NexoraException.class);
    }
}
