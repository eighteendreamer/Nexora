package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 订阅聚合（{@code 02} §四 —— <b>唯一有业务状态的主体</b>）。
 *
 * <h2>⚠️ 状态机在 {@link SubscriptionStatus}</h2>
 * <p>本类<b>不重写</b>转移表：所有转换都经 {@code requireTransitionTo}（`MEMORY.md` 1.8①：
 * 同一规则只有一个实现）。
 *
 * <h2>⚠️ 一个租户至多一个活跃订阅</h2>
 * <p>库层用<b>部分唯一索引</b>保证（{@code uk_billing_subscription_active}）——
 * 本类**不做**「先查再插」（那是两个事务之间的竞态）。
 */
public final class Subscription {

    private final Long id;
    private final long tenantId;
    private final long planId;
    private final SubscriptionStatus status;
    private final Instant startedAt;
    private final Instant currentPeriodStart;
    private final Instant currentPeriodEnd;
    private final Instant trialEndsAt;
    private final Instant cancelledAt;
    private final Instant expiredAt;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Subscription(
            Long id,
            long tenantId,
            long planId,
            SubscriptionStatus status,
            Instant startedAt,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant trialEndsAt,
            Instant cancelledAt,
            Instant expiredAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.planId = planId;
        this.status = status;
        this.startedAt = startedAt;
        this.currentPeriodStart = currentPeriodStart;
        this.currentPeriodEnd = currentPeriodEnd;
        this.trialEndsAt = trialEndsAt;
        this.cancelledAt = cancelledAt;
        this.expiredAt = expiredAt;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建订阅。
     *
     * @param tenantId 租户（⚠️ 不能是 0）
     * @param planId   套餐
     * @param period   计费周期（来自套餐）
     * @param trialDays 试用天数（0 = 无试用）
     * @param now      时间
     * @return 聚合（`TRIALING` 或 `ACTIVE`）
     * @throws NexoraException 平台租户（400）
     */
    public static Subscription create(
            long tenantId, long planId, BillingPeriod period, int trialDays, Instant now) {
        if (tenantId == 0L) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_TENANT_NOT_BILLABLE, "平台租户不参与订阅计费");
        }
        if (trialDays < 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "试用天数不能为负：" + trialDays);
        }
        boolean trial = trialDays > 0;
        return new Subscription(
                null,
                tenantId,
                planId,
                trial ? SubscriptionStatus.TRIALING : SubscriptionStatus.ACTIVE,
                now,
                now,
                period.advance(now),
                trial ? now.plusSeconds(trialDays * 86_400L) : null,
                null,
                null,
                0L,
                now,
                now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id                 标识
     * @param tenantId           租户
     * @param planId             套餐
     * @param status             状态
     * @param startedAt          开始
     * @param currentPeriodStart 当前周期开始
     * @param currentPeriodEnd   当前周期结束
     * @param trialEndsAt        试用结束（可空）
     * @param cancelledAt        取消时刻（可空）
     * @param expiredAt          到期时刻（可空）
     * @param version            版本
     * @param createdAt          创建
     * @param updatedAt          更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Subscription restore(
            Long id,
            long tenantId,
            long planId,
            SubscriptionStatus status,
            Instant startedAt,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant trialEndsAt,
            Instant cancelledAt,
            Instant expiredAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Subscription(
                id, tenantId, planId, status, startedAt, currentPeriodStart, currentPeriodEnd,
                trialEndsAt, cancelledAt, expiredAt, version, createdAt, updatedAt);
    }

    /**
     * 改订（⚠️ 立即生效；差额不结算 —— {@code 01} D2107）。
     *
     * @param newPlanId 新套餐
     * @param now       时间
     * @return 新实例
     * @throws NexoraException 终态（409）
     */
    public Subscription changePlan(long newPlanId, Instant now) {
        requireNotTerminal("改订");
        if (newPlanId == planId) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION, "已经在这个套餐上（无需改订）");
        }
        return copy(status, newPlanId, trialEndsAt, cancelledAt, expiredAt,
                currentPeriodStart, currentPeriodEnd, now);
    }

    /**
     * 激活（首张账单付清 / 逾期账单付清）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Subscription activate(Instant now) {
        status.requireTransitionTo(SubscriptionStatus.ACTIVE);
        return copy(SubscriptionStatus.ACTIVE, planId, trialEndsAt, null, null,
                currentPeriodStart, currentPeriodEnd, now);
    }

    /**
     * 标记逾期。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Subscription markPastDue(Instant now) {
        status.requireTransitionTo(SubscriptionStatus.PAST_DUE);
        return copy(SubscriptionStatus.PAST_DUE, planId, trialEndsAt, null, null,
                currentPeriodStart, currentPeriodEnd, now);
    }

    /**
     * 取消（立即生效，不退已付周期）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Subscription cancel(Instant now) {
        status.requireTransitionTo(SubscriptionStatus.CANCELLED);
        return copy(SubscriptionStatus.CANCELLED, planId, trialEndsAt, now, null,
                currentPeriodStart, currentPeriodEnd, now);
    }

    /**
     * 到期（⚠️ 由人点，无调度器）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Subscription expire(Instant now) {
        status.requireTransitionTo(SubscriptionStatus.EXPIRED);
        return copy(SubscriptionStatus.EXPIRED, planId, trialEndsAt, null, now,
                currentPeriodStart, currentPeriodEnd, now);
    }

    /**
     * 推进一个周期（出账并付清后调用）。
     *
     * @param period 计费周期
     * @param now    时间
     * @return 新实例
     */
    public Subscription advancePeriod(BillingPeriod period, Instant now) {
        requireNotTerminal("推进周期");
        return copy(status, planId, trialEndsAt, cancelledAt, expiredAt,
                currentPeriodEnd, period.advance(currentPeriodEnd), now);
    }

    /** 终态拒绝（改订 / 推进周期这类「改业务内容」的动作）。 */
    private void requireNotTerminal(String action) {
        if (status.isTerminal()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "订阅已是终态（" + status + "），不能" + action);
        }
    }

    @SuppressWarnings("ParameterNumber")
    private Subscription copy(
            SubscriptionStatus nextStatus,
            long nextPlanId,
            Instant nextTrialEndsAt,
            Instant nextCancelledAt,
            Instant nextExpiredAt,
            Instant nextPeriodStart,
            Instant nextPeriodEnd,
            Instant now) {
        return new Subscription(
                id, tenantId, nextPlanId, nextStatus, startedAt, nextPeriodStart, nextPeriodEnd,
                nextTrialEndsAt, nextCancelledAt, nextExpiredAt, version, createdAt, now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 套餐 */
    public long planId() {
        return planId;
    }

    /** @return 状态 */
    public SubscriptionStatus status() {
        return status;
    }

    /** @return 开始时刻 */
    public Instant startedAt() {
        return startedAt;
    }

    /** @return 当前周期开始 */
    public Instant currentPeriodStart() {
        return currentPeriodStart;
    }

    /** @return 当前周期结束 */
    public Instant currentPeriodEnd() {
        return currentPeriodEnd;
    }

    /** @return 试用结束（可空） */
    public Instant trialEndsAt() {
        return trialEndsAt;
    }

    /** @return 取消时刻（可空） */
    public Instant cancelledAt() {
        return cancelledAt;
    }

    /** @return 到期时刻（可空） */
    public Instant expiredAt() {
        return expiredAt;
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
