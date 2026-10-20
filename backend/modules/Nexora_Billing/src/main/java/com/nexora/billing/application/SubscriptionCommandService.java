package com.nexora.billing.application;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.BillingPeriod;
import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.billing.infrastructure.BillingSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 订阅写操作（{@code 04} §2.2 端点 7 / 8）。
 *
 * <h2>⚠️ 一个租户至多一个活跃订阅</h2>
 * <p>不在这里「先查再插」—— 库层部分唯一索引是闸门（{@code uk_billing_subscription_active}），
 * 仓储把冲突翻成 409（{@code MEMORY.md} 4.15）。
 */
@Component("billingSubscriptionCommandService")
public class SubscriptionCommandService {

    private final SubscriptionStore subscriptionStore;

    private final CatalogStore catalogStore;

    private final BillingSettings settings;

    private final BillingWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param subscriptionStore 订阅仓储
     * @param catalogStore      商品/套餐仓储（取周期与试用天数）
     * @param settings          配置（试用天数上限）
     * @param writeSupport      写支持（审计）
     */
    public SubscriptionCommandService(
            SubscriptionStore subscriptionStore,
            CatalogStore catalogStore,
            BillingSettings settings,
            BillingWriteSupport writeSupport) {
        this.subscriptionStore = subscriptionStore;
        this.catalogStore = catalogStore;
        this.settings = settings;
        this.writeSupport = writeSupport;
    }

    /**
     * 新建订阅。
     *
     * @param tenantId  租户
     * @param planId    套餐
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 套餐不存在（404）/ 停用（409）/ 已有活跃（409）
     */
    @Transactional
    public BillingViews.SubscriptionView create(
            long tenantId, Long planId, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "新建订阅");
        if (planId == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定套餐（planId）");
        }
        Plan plan = catalogStore.findPlan(planId).orElseThrow(() -> new NexoraException(
                BillingErrorCode.BILLING_PLAN_NOT_FOUND, "套餐不存在"));
        plan.requireSubscribable();
        // ⚠️ 试用天数取「套餐配的」与「租户配置上限」的**较小值**（配置只能收紧）
        int trialDays = Math.min(plan.trialDays(), settings.maxTrialDays(tenantId));
        Subscription created = subscriptionStore.insert(
                Subscription.create(tenantId, planId, plan.period(), trialDays, now));
        writeSupport.audit(
                created.id(),
                BillingWriteSupport.ACTION_SUBSCRIPTION_SAVE,
                true,
                "新建订阅（套餐 " + plan.code() + "，状态 " + created.status()
                        + "，试用至 " + created.trialEndsAt() + "）");
        return BillingViews.SubscriptionView.of(created);
    }

    /**
     * 改订 / 取消 / 到期（{@code action} 三选一）。
     *
     * @param tenantId  租户
     * @param id        订阅
     * @param action    `CHANGE_PLAN` / `CANCEL` / `EXPIRE`
     * @param newPlanId 新套餐（仅 `CHANGE_PLAN`）
     * @param version   期望版本（必填）
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺 version（400）/ 不存在（404）/ 非法转换（409）
     */
    @Transactional
    public BillingViews.SubscriptionView update(
            long tenantId,
            long id,
            String action,
            Long newPlanId,
            Long version,
            Boolean confirmed,
            Instant now) {
        CommandSupport.requireConfirmed(confirmed, "修改订阅");
        if (version == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改订阅必须携带 version（乐观锁）");
        }
        Subscription current = subscriptionStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_SUBSCRIPTION_NOT_FOUND, "订阅不存在"));
        BillingWriteSupport.requireVersionMatches(version, current.version());

        String normalized = action == null ? "" : action.trim().toUpperCase(java.util.Locale.ROOT);
        Subscription updated = switch (normalized) {
            case "CHANGE_PLAN" -> current.changePlan(
                    requirePlan(tenantId, newPlanId, current.planId()), now);
            case "CANCEL" -> current.cancel(now);
            case "EXPIRE" -> current.expire(now);
            default -> throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "action 只能是 CHANGE_PLAN / CANCEL / EXPIRE，实际：" + action);
        };
        Subscription persisted = subscriptionStore.updateWithVersion(updated)
                .orElseThrow(BillingWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                BillingWriteSupport.ACTION_SUBSCRIPTION_SAVE,
                true,
                "订阅 " + normalized + "（" + current.status() + " → " + persisted.status()
                        + (normalized.equals("CHANGE_PLAN")
                                ? "，套餐 " + current.planId() + " → " + persisted.planId()
                                : "")
                        + "）");
        return BillingViews.SubscriptionView.of(persisted);
    }

    /** 校验新套餐存在且可订阅（改订也要求「目标套餐是启用的」）。 */
    private long requirePlan(long tenantId, Long newPlanId, long currentPlanId) {
        if (newPlanId == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "改订必须指定新套餐（newPlanId）");
        }
        Plan plan = catalogStore.findPlan(newPlanId).orElseThrow(() -> new NexoraException(
                BillingErrorCode.BILLING_PLAN_NOT_FOUND, "目标套餐不存在"));
        plan.requireSubscribable();
        return plan.id();
    }
}
