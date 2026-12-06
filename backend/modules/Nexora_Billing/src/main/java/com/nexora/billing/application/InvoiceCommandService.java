package com.nexora.billing.application;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Coupon;
import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceLine;
import com.nexora.billing.domain.model.Money;
import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.billing.domain.repository.CouponStore;
import com.nexora.billing.domain.repository.InvoiceStore;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账单写操作（{@code 04} §2.3 端点 11 / 12 + 用券）。
 *
 * <h2>⚠️⚠️ 出账是<b>幂等</b>的（{@code 01} D2108）</h2>
 * <p>同一订阅同一周期**只能有一张**账单。重复点「生成」→ 返回**已有那张**（{@code created=false}），
 * 不是 409：用户想的那张就在那儿。
 *
 * <p>⚠️ 并发下「先查再插」仍有窗口 → 插入撞 {@code uk_billing_invoice_period} 时
 * <b>再查一次</b>并返回已有那张（{@code MEMORY.md} 4.15）。
 */
@Component("billingInvoiceCommandService")
public class InvoiceCommandService {

    private final InvoiceStore invoiceStore;

    private final SubscriptionStore subscriptionStore;

    private final CatalogStore catalogStore;

    private final CouponStore couponStore;

    private final BillingWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param invoiceStore      账单仓储
     * @param subscriptionStore 订阅仓储
     * @param catalogStore      套餐仓储（取价格与周期）
     * @param couponStore       券仓储
     * @param writeSupport      写支持
     */
    public InvoiceCommandService(
            InvoiceStore invoiceStore,
            SubscriptionStore subscriptionStore,
            CatalogStore catalogStore,
            CouponStore couponStore,
            BillingWriteSupport writeSupport) {
        this.invoiceStore = invoiceStore;
        this.subscriptionStore = subscriptionStore;
        this.catalogStore = catalogStore;
        this.couponStore = couponStore;
        this.writeSupport = writeSupport;
    }

    /**
     * 出账（按当前周期生成一张草稿账单）。
     *
     * @param tenantId       租户
     * @param subscriptionId 订阅
     * @param confirmed      二次确认
     * @param now            时间
     * @return 结果（{@code created} 区分 201 / 200）
     * @throws NexoraException 缺确认（428）/ 订阅不存在（404）/ 套餐不存在（404）
     */
    @Transactional
    public BillingViews.IssueResult issue(
            long tenantId, long subscriptionId, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "生成账单");
        Subscription subscription = subscriptionStore.findById(tenantId, subscriptionId)
                .orElseThrow(() -> new NexoraException(
                        BillingErrorCode.BILLING_SUBSCRIPTION_NOT_FOUND, "订阅不存在"));

        Optional<Invoice> existing = invoiceStore.findByPeriod(
                tenantId, subscriptionId, subscription.currentPeriodStart());
        if (existing.isPresent()) {
            return new BillingViews.IssueResult(
                    BillingViews.InvoiceView.of(existing.get()), false);
        }

        Plan plan = catalogStore.findPlan(subscription.planId()).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_PLAN_NOT_FOUND, "订阅指向的套餐不存在"));
        Invoice draft = Invoice.draft(
                tenantId,
                subscriptionId,
                subscription.currentPeriodStart(),
                subscription.currentPeriodEnd(),
                plan.price().currency(),
                List.of(InvoiceLine.of(
                        plan.name() + "（" + plan.period() + "）", 1, plan.price().amountMinor())),
                subscription.currentPeriodEnd(),
                now);
        Invoice saved;
        try {
            saved = invoiceStore.insert(draft);
        } catch (DuplicateKeyException concurrent) {
            // ⚠️ 并发：别人刚插了同一周期的账单 → 返回那张（仍然是幂等，不是错误）
            Invoice winner = invoiceStore.findByPeriod(
                            tenantId, subscriptionId, subscription.currentPeriodStart())
                    .orElseThrow(() -> new NexoraException(
                            BillingErrorCode.BILLING_INVOICE_NOT_FOUND,
                            "并发出账冲突但查不到已有账单（请重试）"));
            return new BillingViews.IssueResult(BillingViews.InvoiceView.of(winner), false);
        }
        writeSupport.audit(
                saved.id(),
                BillingWriteSupport.ACTION_INVOICE_ISSUE,
                true,
                "出账（订阅 " + subscriptionId + "，" + saved.total().amountMinor()
                        + " " + saved.total().currency() + "）");
        return new BillingViews.IssueResult(BillingViews.InvoiceView.of(saved), true);
    }

    /**
     * 开单 / 作废。
     *
     * @param tenantId  租户
     * @param id        账单
     * @param action    `OPEN` / `VOID`
     * @param version   期望版本
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺 version（400）/ 不存在（404）/ 非法转换（409）
     */
    @Transactional
    public BillingViews.InvoiceView updateStatus(
            long tenantId, long id, String action, Long version, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "修改账单状态");
        if (version == null) {
            throw new NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "修改账单必须携带 version（乐观锁）");
        }
        Invoice current = invoiceStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_INVOICE_NOT_FOUND, "账单不存在"));
        BillingWriteSupport.requireVersionMatches(version, current.version());

        String normalized = action == null ? "" : action.trim().toUpperCase(java.util.Locale.ROOT);
        Invoice updated = switch (normalized) {
            case "OPEN" -> current.open(now);
            case "VOID" -> current.voidInvoice(now);
            default -> throw new NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "action 只能是 OPEN / VOID，实际：" + action);
        };
        Invoice persisted = invoiceStore.updateWithVersion(updated)
                .orElseThrow(BillingWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                BillingWriteSupport.ACTION_INVOICE_ISSUE,
                true,
                "账单 " + normalized + "（" + current.status() + " → " + persisted.status() + "）");
        return BillingViews.InvoiceView.of(persisted);
    }

    /**
     * 用券（改折扣与应付）。
     *
     * @param tenantId  租户
     * @param id        账单
     * @param code      券码
     * @param version   期望版本
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 券不可用（409）/ 账单不可改折扣（409）
     */
    @Transactional
    public BillingViews.InvoiceView applyCoupon(
            long tenantId, long id, String code, Long version, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "使用优惠券");
        if (version == null) {
            throw new NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
                    "用券必须携带 version（乐观锁）");
        }
        Invoice current = invoiceStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_INVOICE_NOT_FOUND, "账单不存在"));
        BillingWriteSupport.requireVersionMatches(version, current.version());

        Coupon coupon = couponStore.findByCode(code).orElseThrow(() -> new NexoraException(
                BillingErrorCode.BILLING_COUPON_NOT_FOUND, "优惠券不存在：" + code));
        Money discount = coupon.discountFor(current.subtotal(), now);
        Invoice updated = current.applyDiscount(discount, coupon.id(), now);
        Invoice persisted = invoiceStore.updateWithVersion(updated)
                .orElseThrow(BillingWriteSupport::concurrent);
        couponStore.insertRedemption(tenantId, coupon.id(), persisted.id(),
                discount.amountMinor(), now);
        couponStore.updateWithVersion(coupon.redeem(now))
                .orElseThrow(BillingWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                BillingWriteSupport.ACTION_COUPON_REDEEM,
                true,
                "用券 " + coupon.code() + "（折扣 " + discount.amountMinor() + " "
                        + discount.currency() + "，应付 → " + persisted.total().amountMinor() + "）");
        return BillingViews.InvoiceView.of(persisted);
    }
}
