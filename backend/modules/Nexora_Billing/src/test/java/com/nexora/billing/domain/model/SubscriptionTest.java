package com.nexora.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 订阅聚合与状态机（{@code 09} 的 2109–2123）。
 *
 * <h2>⚠️ 这一组里最要紧的三条</h2>
 * <ol>
 *   <li><b>终态不可离开</b>（2117/2118）；</li>
 *   <li>⚠️ <b>不能回到 TRIALING</b>（2119）—— 否则「取消再试用」可以无限白嫖；</li>
 *   <li>⚠️ <b>自转换拒绝</b>（2120）—— 它看起来「无害」，但会让「取消」在状态没变时静默成功。</li>
 * </ol>
 */
@DisplayName("Subscription：8 条合法转换 / 终态 / 回试用 / 自转换 / 周期")
class SubscriptionTest {

    private static final Instant NOW = Instant.parse("2026-10-20T00:00:00Z");

    private static Subscription trialing() {
        return Subscription.create(7L, 3L, BillingPeriod.MONTH, 14, NOW);
    }

    private static Subscription restored(SubscriptionStatus status) {
        return Subscription.restore(
                1L,
                7L,
                3L,
                status,
                NOW,
                NOW,
                NOW.plusSeconds(30 * 86_400L),
                null,
                status == SubscriptionStatus.CANCELLED ? NOW : null,
                status == SubscriptionStatus.EXPIRED ? NOW : null,
                0L,
                NOW,
                NOW);
    }

    // ── 8 条合法转换（2109–2116）──────────────────────────────

    @Test
    @DisplayName("2109 TRIALING → ACTIVE")
    void 试用转生效() {
        assertThat(trialing().activate(NOW).status()).isEqualTo(SubscriptionStatus.ACTIVE);
    }

    @Test
    @DisplayName("2110 TRIALING → CANCELLED（试用期取消）")
    void 试用期取消() {
        Subscription cancelled = trialing().cancel(NOW.plusSeconds(60));
        assertThat(cancelled.status()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(cancelled.cancelledAt()).isNotNull();
    }

    @Test
    @DisplayName("2111 TRIALING → EXPIRED（试用到期未付）")
    void 试用到期() {
        assertThat(trialing().expire(NOW).status()).isEqualTo(SubscriptionStatus.EXPIRED);
    }

    @Test
    @DisplayName("2112 ACTIVE → PAST_DUE")
    void 生效转逾期() {
        assertThat(restored(SubscriptionStatus.ACTIVE).markPastDue(NOW).status())
                .isEqualTo(SubscriptionStatus.PAST_DUE);
    }

    @Test
    @DisplayName("2113 ACTIVE → CANCELLED")
    void 生效取消() {
        assertThat(restored(SubscriptionStatus.ACTIVE).cancel(NOW).status())
                .isEqualTo(SubscriptionStatus.CANCELLED);
    }

    @Test
    @DisplayName("2114 PAST_DUE → ACTIVE（逾期付清）")
    void 逾期付清() {
        Subscription active = restored(SubscriptionStatus.PAST_DUE).activate(NOW);
        assertThat(active.status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(active.cancelledAt()).isNull();
    }

    @Test
    @DisplayName("2115 PAST_DUE → EXPIRED")
    void 逾期到期() {
        assertThat(restored(SubscriptionStatus.PAST_DUE).expire(NOW).status())
                .isEqualTo(SubscriptionStatus.EXPIRED);
    }

    @Test
    @DisplayName("2116 PAST_DUE → CANCELLED")
    void 逾期取消() {
        assertThat(restored(SubscriptionStatus.PAST_DUE).cancel(NOW).status())
                .isEqualTo(SubscriptionStatus.CANCELLED);
    }

    // ── 非法转换 ────────────────────────────────────────────

    @Test
    @DisplayName("⚠️ 2117 终态不可离开：CANCELLED → ACTIVE")
    void 已取消不能复活() {
        assertThatThrownBy(() -> restored(SubscriptionStatus.CANCELLED).activate(NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_ILLEGAL_TRANSITION));
    }

    @Test
    @DisplayName("⚠️ 2118 终态不可离开：EXPIRED → ACTIVE")
    void 已到期不能复活() {
        assertThatThrownBy(() -> restored(SubscriptionStatus.EXPIRED).activate(NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️⚠️ 2119 任何状态都不能回到 TRIALING（试用只有一次）")
    void 不能回到试用() {
        for (SubscriptionStatus status : SubscriptionStatus.values()) {
            assertThat(status.allowedTargets())
                    .as("%s 不应能转到 TRIALING", status)
                    .doesNotContain(SubscriptionStatus.TRIALING);
        }
    }

    @Test
    @DisplayName("⚠️ 2120 自转换拒绝：ACTIVE → ACTIVE")
    void 自转换拒绝() {
        assertThatThrownBy(() -> restored(SubscriptionStatus.ACTIVE).activate(NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_ILLEGAL_TRANSITION));
    }

    @Test
    @DisplayName("2121 改订立即生效：planId 变、status 不变")
    void 改订() {
        Subscription changed = restored(SubscriptionStatus.ACTIVE).changePlan(9L, NOW);
        assertThat(changed.planId()).isEqualTo(9L);
        assertThat(changed.status()).isEqualTo(SubscriptionStatus.ACTIVE);
    }

    @Test
    @DisplayName("⚠️ 改订到同一个套餐 → 409（不是「无操作」）")
    void 改订到同一套餐() {
        assertThatThrownBy(() -> restored(SubscriptionStatus.ACTIVE).changePlan(3L, NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_ILLEGAL_TRANSITION));
    }

    @Test
    @DisplayName("⚠️ 终态不能改订 / 不能推进周期")
    void 终态不能改业务内容() {
        assertThatThrownBy(() -> restored(SubscriptionStatus.CANCELLED).changePlan(9L, NOW))
                .isInstanceOf(NexoraException.class);
        assertThatThrownBy(() -> restored(SubscriptionStatus.EXPIRED)
                        .advancePeriod(BillingPeriod.MONTH, NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ── 周期与租户（2122–2123）────────────────────────────────

    @Test
    @DisplayName("2122 取消写 cancelledAt（非空）")
    void 取消写时间戳() {
        assertThat(restored(SubscriptionStatus.ACTIVE).cancel(NOW).cancelledAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("⚠️ 2123 周期由建时算一次：MONTH 加 1 个日历月（不是 30 天）")
    void 月付周期用日历加法() {
        Instant jan31 = Instant.parse("2026-01-31T00:00:00Z");
        Subscription monthly = Subscription.create(7L, 3L, BillingPeriod.MONTH, 0, jan31);
        assertThat(monthly.currentPeriodEnd())
                .as("1 月 31 日 + 1 月 = 2 月 28 日（夹取），不是 3 月 2 日")
                .isEqualTo(Instant.parse("2026-02-28T00:00:00Z"));
        assertThat(monthly.status()).as("无试用 → 直接 ACTIVE").isEqualTo(SubscriptionStatus.ACTIVE);
    }

    @Test
    @DisplayName("年付周期加 1 个日历年")
    void 年付周期() {
        Subscription yearly = Subscription.create(7L, 3L, BillingPeriod.YEAR, 0, NOW);
        assertThat(yearly.currentPeriodEnd()).isEqualTo(Instant.parse("2027-10-20T00:00:00Z"));
    }

    @Test
    @DisplayName("⚠️ 2140 平台租户（0）不能订阅")
    void 平台租户不能订阅() {
        assertThatThrownBy(() -> Subscription.create(0L, 3L, BillingPeriod.MONTH, 0, NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_TENANT_NOT_BILLABLE));
    }

    @Test
    @DisplayName("有试用天数 → TRIALING + trialEndsAt")
    void 有试用() {
        Subscription trial = trialing();
        assertThat(trial.status()).isEqualTo(SubscriptionStatus.TRIALING);
        assertThat(trial.trialEndsAt()).isEqualTo(NOW.plusSeconds(14 * 86_400L));
    }

    @Test
    @DisplayName("推进周期：新周期从旧周期结束处开始（不累积漂移）")
    void 推进周期() {
        Subscription first = Subscription.create(7L, 3L, BillingPeriod.MONTH, 0, NOW);
        Subscription second = first.advancePeriod(BillingPeriod.MONTH, NOW);
        assertThat(second.currentPeriodStart()).isEqualTo(first.currentPeriodEnd());
        assertThat(second.currentPeriodEnd()).isEqualTo(Instant.parse("2026-12-20T00:00:00Z"));
    }
}
