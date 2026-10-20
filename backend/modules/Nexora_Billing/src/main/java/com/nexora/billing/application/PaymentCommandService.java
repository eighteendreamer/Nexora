package com.nexora.billing.application;

import com.nexora.billing.adapter.output.payment.PaymentProviderRegistry;
import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.model.SubscriptionStatus;
import com.nexora.billing.domain.port.PaymentIntent;
import com.nexora.billing.domain.port.PaymentRequest;
import com.nexora.billing.domain.port.PaymentResult;
import com.nexora.billing.domain.repository.InvoiceStore;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 支付写操作（{@code 04} §2.4 端点 13 / 14）。
 *
 * <h2>⚠️⚠️ 确认支付要<b>连带两件事</b></h2>
 * <ol>
 *   <li>账单 `OPEN → PAID`；</li>
 *   <li>订阅 `TRIALING` / `PAST_DUE` → `ACTIVE`（首张账单付清 / 逾期付清）。</li>
 * </ol>
 * <p>⚠️ 两件事在**同一个事务**里：只改支付不改账单，会让「收到钱了但账单还欠着」
 * 变成一种可以存在的状态。
 */
@Component("billingPaymentCommandService")
public class PaymentCommandService {

    private final PaymentStore paymentStore;

    private final InvoiceStore invoiceStore;

    private final SubscriptionStore subscriptionStore;

    private final PaymentProviderRegistry registry;

    private final BillingWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param paymentStore      支付仓储
     * @param invoiceStore      账单仓储
     * @param subscriptionStore 订阅仓储（确认后激活）
     * @param registry          渠道注册表
     * @param writeSupport      写支持
     */
    public PaymentCommandService(
            PaymentStore paymentStore,
            InvoiceStore invoiceStore,
            SubscriptionStore subscriptionStore,
            PaymentProviderRegistry registry,
            BillingWriteSupport writeSupport) {
        this.paymentStore = paymentStore;
        this.invoiceStore = invoiceStore;
        this.subscriptionStore = subscriptionStore;
        this.registry = registry;
        this.writeSupport = writeSupport;
    }

    /**
     * 发起支付。
     *
     * @param tenantId  租户
     * @param invoiceId 账单
     * @param provider  渠道（可空 → `MANUAL`）
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 账单不存在（404）/ 不可收款（409）/ 渠道未接入（502）
     */
    @Transactional
    public BillingViews.PaymentView create(
            long tenantId, long invoiceId, String provider, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "发起支付");
        Invoice invoice = invoiceStore.findById(tenantId, invoiceId).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_INVOICE_NOT_FOUND, "账单不存在"));
        invoice.requirePayable();

        ProviderCode code = ProviderCode.parseOrManual(provider);
        PaymentIntent intent = registry.require(code).create(new PaymentRequest(
                tenantId, invoiceId, invoice.total().amountMinor(),
                invoice.total().currency()));
        Payment payment = paymentStore.insert(
                Payment.create(invoice, code, intent.externalId(), now));
        writeSupport.audit(
                payment.id(),
                BillingWriteSupport.ACTION_PAYMENT_CONFIRM,
                true,
                "发起支付（渠道 " + code + "，流水号 " + payment.externalId() + "，"
                        + payment.amount().amountMinor() + " " + payment.amount().currency() + "）");
        return BillingViews.PaymentView.of(payment);
    }

    /**
     * 确认 / 标记失败 / 取消。
     *
     * @param tenantId  租户
     * @param id        支付
     * @param action    `CONFIRM` / `FAIL` / `CANCEL`
     * @param reason    失败原因（`FAIL` 必填）
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 非法转换（409）/ 渠道未接入（502）
     */
    @Transactional
    public BillingViews.PaymentView update(
            long tenantId, long id, String action, String reason, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "修改支付状态");
        Payment current = paymentStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_PAYMENT_NOT_FOUND, "支付记录不存在"));
        String normalized = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);

        Payment persisted = switch (normalized) {
            case "CONFIRM" -> confirmPayment(tenantId, current, now);
            case "FAIL" -> paymentStore
                    .updateWithVersion(current.fail(reason, now))
                    .orElseThrow(BillingWriteSupport::concurrent);
            case "CANCEL" -> paymentStore
                    .updateWithVersion(current.cancel(now))
                    .orElseThrow(BillingWriteSupport::concurrent);
            default -> throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "action 只能是 CONFIRM / FAIL / CANCEL，实际：" + action);
        };
        if (!normalized.equals("CONFIRM")) {
            writeSupport.audit(
                    persisted.id(),
                    BillingWriteSupport.ACTION_PAYMENT_CONFIRM,
                    true,
                    "支付 " + normalized + "（" + current.status() + " → " + persisted.status()
                            + "，" + (reason == null ? "" : "原因：" + reason) + "）");
        }
        return BillingViews.PaymentView.of(persisted);
    }

    /** 确认到账：问渠道 → 改支付 → 改账单 → 激活订阅（同一事务）。 */
    private Payment confirmPayment(long tenantId, Payment current, Instant now) {
        PaymentResult result = registry.require(current.provider()).confirm(current.externalId());
        if (!result.succeeded()) {
            // ⚠️ 渠道说没成功 → 落 FAILED（不是抛异常：这是一次「结果」不是「错误」）
            return paymentStore.updateWithVersion(current.fail(result.failureReason(), now))
                    .orElseThrow(BillingWriteSupport::concurrent);
        }
        Payment confirmed = paymentStore.updateWithVersion(current.confirm(now))
                .orElseThrow(BillingWriteSupport::concurrent);

        Invoice invoice = invoiceStore.findById(tenantId, current.invoiceId()).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_INVOICE_NOT_FOUND, "账单不存在"));
        invoiceStore.updateWithVersion(invoice.markPaid(now))
                .orElseThrow(BillingWriteSupport::concurrent);

        subscriptionStore.findActiveByTenant(tenantId)
                .filter(subscription -> subscription.status() != SubscriptionStatus.ACTIVE)
                .ifPresent(subscription -> activate(subscription, now));

        writeSupport.audit(
                confirmed.id(),
                BillingWriteSupport.ACTION_PAYMENT_CONFIRM,
                true,
                "确认到账（⚠️ MANUAL 渠道 = 操作人声明；" + confirmed.amount().amountMinor()
                        + " " + confirmed.amount().currency() + "，账单 " + current.invoiceId()
                        + " → PAID）");
        return confirmed;
    }

    /** 激活订阅（⚠️ 状态机不允许的转换会被 {@code activate} 自己拒掉）。 */
    private void activate(Subscription subscription, Instant now) {
        subscriptionStore.updateWithVersion(subscription.activate(now));
    }
}
