package com.nexora.billing.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.service.MoneyMath;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 账单 / 支付 / 退款（{@code 09} 的 2124–2134）。
 *
 * <h2>⚠️ 三件「不该能构造出来」的坏数据</h2>
 * <ol>
 *   <li>明细金额 ≠ 数量 × 单价（{@code InvoiceLine} 构造器算，不接受外部传）；</li>
 *   <li>账单金额三件套不自洽（只有 {@code applyDiscount} 能改，它走 {@code MoneyMath}）；</li>
 *   <li>支付金额 ≠ 应付（{@code Payment.create} 直接取账单的 {@code total}）。</li>
 * </ol>
 */
@DisplayName("Invoice / Payment / Refund：金额三件套 / 收款前置 / 退款累计")
class InvoicePaymentRefundTest {

    private static final Instant NOW = Instant.parse("2026-10-20T00:00:00Z");

    private static final Instant PERIOD_START = Instant.parse("2026-10-01T00:00:00Z");

    private static final Instant PERIOD_END = Instant.parse("2026-11-01T00:00:00Z");

    /** 一张已定价的 9900 分账单（`DRAFT`）。 */
    private static Invoice draft(long minor) {
        return Invoice.draft(
                        7L,
                        3L,
                        PERIOD_START,
                        PERIOD_END,
                        List.of(InvoiceLine.of("专业版（月付）", 1, minor)),
                        PERIOD_END,
                        NOW)
                .priceWith("CNY", NOW);
    }

    /**
     * 已落库的草稿账单（{@code id = 1}）。
     *
     * <p>⚠️ 支付必须针对**已落库**的账单（{@code Payment.create} 会拒绝 {@code id} 为空的账单）——
     * 所以这里的夹具走 {@code restore}，而不是 {@code draft}（后者 {@code id} 为空）。
     */
    private static Invoice persistedDraft(long minor) {
        return Invoice.restore(
                1L,
                7L,
                3L,
                PERIOD_START,
                PERIOD_END,
                "CNY",
                minor,
                0L,
                minor,
                List.of(InvoiceLine.of("专业版（月付）", 1, minor)),
                null,
                InvoiceStatus.DRAFT,
                PERIOD_END,
                null,
                null,
                0L,
                NOW,
                NOW);
    }

    private static Invoice open(long minor) {
        return persistedDraft(minor).open(NOW);
    }

    private static Invoice paid(long minor) {
        return open(minor).markPaid(NOW);
    }

    private static Payment pending(Invoice invoice) {
        return Payment.create(invoice, ProviderCode.MANUAL, "MANUAL-001", NOW);
    }

    /**
     * 已落库的待确认支付（{@code id = 2}）。
     *
     * <p>⚠️ 退款要挂到 {@code payment_id} 上 → 支付必须已落库（{@code Refund.create} 会拒绝 id 为空）。
     */
    private static Payment persistedPending(Invoice invoice) {
        return Payment.restore(
                2L,
                invoice.tenantId(),
                invoice.id(),
                ProviderCode.MANUAL,
                "MANUAL-001",
                invoice.total().currency(),
                invoice.total().amountMinor(),
                PaymentStatus.PENDING,
                null,
                null,
                0L,
                NOW,
                NOW);
    }

    /** 已落库且已成功的支付。 */
    private static Payment succeeded(Invoice invoice) {
        return persistedPending(invoice).confirm(NOW);
    }

    // ── 账单（2124–2126 / 2139）──────────────────────────────

    @Test
    @DisplayName("2124 定价后金额三件套自洽：subtotal = 9900、discount = 0、total = 9900")
    void 定价自洽() {
        Invoice invoice = draft(9900);
        assertThat(invoice.subtotal().amountMinor()).isEqualTo(9900L);
        assertThat(invoice.discount().amountMinor()).isZero();
        assertThat(invoice.total().amountMinor()).isEqualTo(9900L);
        assertThat(invoice.status()).isEqualTo(InvoiceStatus.DRAFT);
    }

    @Test
    @DisplayName("⚠️ 明细金额由「数量 × 单价」算出，外部传错 → 400")
    void 明细金额不可传错() {
        assertThatThrownBy(() -> new InvoiceLine("x", 2, 100, 999))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
        assertThat(InvoiceLine.of("x", 2, 100).amountMinor()).isEqualTo(200L);
    }

    @Test
    @DisplayName("⚠️ 2125 折扣超过小计 → 400（不是「应付为负」）")
    void 折扣不得超过小计() {
        Invoice invoice = draft(100);
        assertThatThrownBy(() -> invoice.applyDiscount(Money.of(200, "CNY"), 1L, NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
    }

    @Test
    @DisplayName("⚠️ 2139 用券后金额三件套仍自洽（走 MoneyMath）")
    void 用券后自洽() {
        Invoice invoice = draft(9900);
        Money discount = MoneyMath.percentDiscount(
                invoice.subtotal(), PercentBp.of(1000), null);
        Invoice discounted = invoice.applyDiscount(discount, 5L, NOW);
        assertThat(discounted.discount().amountMinor()).isEqualTo(990L);
        assertThat(discounted.total().amountMinor()).isEqualTo(8910L);
        assertThat(discounted.couponId()).isEqualTo(5L);
        assertThat(discounted.total().amountMinor())
                .isEqualTo(discounted.subtotal().amountMinor() - discounted.discount().amountMinor());
    }

    @Test
    @DisplayName("⚠️ 2126 已付账单不可作废、不可再改折扣")
    void 已付账单冻结() {
        Invoice invoice = paid(9900);
        assertThatThrownBy(() -> invoice.voidInvoice(NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_ILLEGAL_TRANSITION));
        assertThatThrownBy(() -> invoice.applyDiscount(Money.of(100, "CNY"), 1L, NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("账单状态机：DRAFT → OPEN → PAID；OPEN → VOID 可以")
    void 账单状态机() {
        assertThat(draft(100).open(NOW).status()).isEqualTo(InvoiceStatus.OPEN);
        assertThat(open(100).markPaid(NOW).status()).isEqualTo(InvoiceStatus.PAID);
        assertThat(open(100).voidInvoice(NOW).status()).isEqualTo(InvoiceStatus.VOID);
        assertThatThrownBy(() -> draft(100).markPaid(NOW))
                .as("DRAFT 不能直接 PAID")
                .isInstanceOf(NexoraException.class);
    }

    // ── 支付（2127–2130）──────────────────────────────────────

    @Test
    @DisplayName("⚠️ 2127 只有 OPEN 能发起支付：DRAFT → 409 INVOICE_NOT_OPEN")
    void 草稿不可收款() {
        assertThatThrownBy(() -> pending(draft(9900)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_INVOICE_NOT_OPEN));
    }

    @Test
    @DisplayName("⚠️ 2128 支付金额 = 账单应付（不由调用方传）")
    void 支付金额取账单() {
        Payment payment = pending(open(9900));
        assertThat(payment.amount().amountMinor()).isEqualTo(9900L);
        assertThat(payment.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payment.provider()).isEqualTo(ProviderCode.MANUAL);
    }

    @Test
    @DisplayName("2129 PENDING → SUCCEEDED 写 confirmedAt")
    void 确认到账() {
        Payment confirmed = persistedPending(open(9900)).confirm(NOW.plusSeconds(60));
        assertThat(confirmed.status()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(confirmed.confirmedAt()).isNotNull();
    }

    @Test
    @DisplayName("⚠️ 2130 终态不可再变：SUCCEEDED → FAILED 409")
    void 支付终态() {
        Payment confirmed = succeeded(open(9900));
        assertThatThrownBy(() -> confirmed.fail("late", NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_ILLEGAL_TRANSITION));
    }

    @Test
    @DisplayName("标记失败必须写原因")
    void 失败必须写原因() {
        assertThatThrownBy(() -> persistedPending(open(9900)).fail("  ", NOW))
                .isInstanceOf(NexoraException.class);
    }

    // ── 退款（2131–2134）──────────────────────────────────────

    @Test
    @DisplayName("⚠️ 2131 退款 > 已付 → 400")
    void 退款超单次() {
        Payment confirmed = succeeded(open(1000));
        assertThatThrownBy(() -> Refund.create(confirmed, 1001L, 0L, "多退", NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_REFUND_EXCEEDS_PAID));
    }

    @Test
    @DisplayName("⚠️⚠️ 2132 部分退款按<b>累计</b>：已退 800 + 再退 300（已付 1000）→ 400")
    void 退款累计() {
        Payment confirmed = succeeded(open(1000));
        Refund first = Refund.create(confirmed, 800L, 0L, "第一次", NOW);
        assertThat(first.amount().amountMinor()).isEqualTo(800L);
        assertThatThrownBy(() -> Refund.create(confirmed, 300L, 800L, "第二次", NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_REFUND_EXCEEDS_PAID));
        // 正好退完是允许的
        assertThat(Refund.create(confirmed, 200L, 800L, "第二次", NOW).amount().amountMinor())
                .isEqualTo(200L);
    }

    @Test
    @DisplayName("⚠️ 2133 对未成功的支付退款 → 400")
    void 未成功不可退() {
        Payment pendingPayment = persistedPending(open(1000));
        assertThatThrownBy(() -> Refund.create(pendingPayment, 100L, 0L, "退", NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("2134 退款理由必填")
    void 退款理由必填() {
        Payment confirmed = succeeded(open(1000));
        assertThatThrownBy(() -> Refund.create(confirmed, 100L, 0L, " ", NOW))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
    }

    @Test
    @DisplayName("退款状态机：PENDING → SUCCEEDED / FAILED，终态不可再变")
    void 退款状态机() {
        Payment confirmed = succeeded(open(1000));
        Refund refund = Refund.create(confirmed, 500L, 0L, "部分退", NOW);
        assertThat(refund.confirm(NOW).status()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(refund.fail("渠道拒绝", NOW).status()).isEqualTo(RefundStatus.FAILED);
        assertThatThrownBy(() -> refund.confirm(NOW).fail("again", NOW))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("退款币种跟支付一致")
    void 退款币种() {
        Payment confirmed = succeeded(open(1000));
        assertThat(Refund.create(confirmed, 100L, 0L, "退", NOW).amount().currency())
                .isEqualTo("CNY");
    }
}
