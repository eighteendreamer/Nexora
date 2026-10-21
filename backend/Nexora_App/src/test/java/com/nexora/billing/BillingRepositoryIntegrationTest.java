package com.nexora.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.BillingPeriod;
import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceLine;
import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Product;
import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.model.Refund;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.billing.domain.repository.InvoiceStore;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.billing.domain.repository.RefundStore;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Transactional;

/**
 * M21 持久化集成测试（{@code 09} §二 —— 真库往返，用例 2142–2149）。
 *
 * <h2>⚠️⚠️ 这组用例验的是「我以为库层挡住了」这件事</h2>
 * <p>领域层已经测过状态机与金额；这里验的是<b>库层闸门</b>：
 * <ul>
 *   <li>部分唯一索引「一个租户至多一个活跃订阅」——★ 且**只挡活跃态**；</li>
 *   <li>{@code (provider, external_id)} 唯一 —— 支付幂等的最后一道；</li>
 *   <li>{@code (subscription_id, period_start)} 唯一 —— 重复出账；</li>
 *   <li>乐观锁 0 行语义；</li>
 *   <li>跨租户读不到。</li>
 * </ul>
 *
 * ⚠️ 每个用例**最多一次数据库级失败**（PG 唯一冲突会让事务进入 25P02 —— {@code MEMORY.md} 2.24⑥）。
 */
@Transactional
class BillingRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_210_001L;

    private static final Instant NOW = Instant.parse("2026-10-20T00:00:00Z");

    private static final Instant PERIOD_START = Instant.parse("2026-10-01T00:00:00Z");

    private static final Instant PERIOD_END = Instant.parse("2026-11-01T00:00:00Z");

    @Autowired
    private CatalogStore catalogStore;

    @Autowired
    private SubscriptionStore subscriptionStore;

    @Autowired
    private InvoiceStore invoiceStore;

    @Autowired
    private PaymentStore paymentStore;

    @Autowired
    private RefundStore refundStore;

    /** 平台级的商品 + 套餐（每个用例自己建，事务回滚后不留痕）。 */
    private Plan newPlan() {
        String code = "p" + System.nanoTime();
        Product product = catalogStore.insertProduct(
                Product.create("prod-" + System.nanoTime(), "专业版", null, NOW));
        return catalogStore.insertPlan(Plan.create(
                product.id(), code, "专业版月付", null, 9900L, "CNY", BillingPeriod.MONTH, 0, 30,
                NOW));
    }

    private Subscription newSubscription(long tenantId, long planId) {
        return subscriptionStore.insert(
                Subscription.create(tenantId, planId, BillingPeriod.MONTH, 0, NOW));
    }

    private Invoice newOpenInvoice(long tenantId, long subscriptionId) {
        Invoice draft = Invoice.draft(
                tenantId,
                subscriptionId,
                PERIOD_START,
                PERIOD_END,
                "CNY",
                List.of(InvoiceLine.of("专业版（月付）", 1, 9900L)),
                PERIOD_END,
                NOW);
        // ⚠️ open() 返回**新聚合**，必须落库 —— 只调 open() 不 update 的话，
        //    库里仍是 DRAFT，而内存对象是 OPEN（测试与生产会分叉）。
        Invoice inserted = invoiceStore.insert(draft);
        return invoiceStore.updateWithVersion(inserted.open(NOW)).orElseThrow();
    }

    @Test
    @DisplayName("2142 往返：商品 / 套餐 / 订阅 / 账单（含 jsonb 明细）/ 支付 / 退款")
    void 往返() {
        Plan plan = newPlan();
        assertThat(plan.id()).isNotNull();
        assertThat(plan.price().amountMinor()).as("价格往返不丢精度").isEqualTo(9900L);

        Subscription subscription = newSubscription(TENANT, plan.id());
        assertThat(subscription.id()).isNotNull();
        assertThat(subscription.status().name()).isEqualTo("ACTIVE");

        Invoice invoice = newOpenInvoice(TENANT, subscription.id());
        assertThat(invoice.id()).isNotNull();
        assertThat(invoice.status().name()).isEqualTo("OPEN");

        Invoice loaded = invoiceStore.findById(TENANT, invoice.id()).orElseThrow();
        assertThat(loaded.lines()).as("jsonb 明细往返").hasSize(1);
        assertThat(loaded.lines().get(0).description()).isEqualTo("专业版（月付）");
        assertThat(loaded.lines().get(0).amountMinor()).isEqualTo(9900L);
        assertThat(loaded.total().amountMinor()).isEqualTo(9900L);

        Payment payment = paymentStore.insert(Payment.create(
                loaded, ProviderCode.MANUAL, "MANUAL-" + System.nanoTime(), NOW));
        Payment confirmed = paymentStore.updateWithVersion(payment.confirm(NOW)).orElseThrow();
        assertThat(confirmed.status().name()).isEqualTo("SUCCEEDED");
        assertThat(paymentStore.findSucceededByInvoice(TENANT, invoice.id())).isPresent();

        Refund refund = refundStore.insert(Refund.create(confirmed, 1000L, 0L, "部分退款", NOW));
        assertThat(refundStore.findById(TENANT, refund.id()).orElseThrow().reason())
                .isEqualTo("部分退款");
    }

    @Test
    @DisplayName("⚠️⚠️ 2144 同租户第二个活跃订阅 → 409（库层部分唯一索引）")
    void 第二个活跃订阅被拒() {
        Plan plan = newPlan();
        newSubscription(TENANT, plan.id());
        // ⚠️ 本用例**唯一**一次数据库级失败
        assertThatThrownBy(() -> newSubscription(TENANT, plan.id()))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_SUBSCRIPTION_EXISTS));
    }

    @Test
    @DisplayName("⚠️ 2145 第二个<b>已取消</b>订阅 → 允许（部分索引只挡活跃态）")
    void 已取消订阅不占名额() {
        Plan plan = newPlan();
        Subscription first = newSubscription(TENANT, plan.id());
        Subscription cancelled =
                subscriptionStore.updateWithVersion(first.cancel(NOW.plusSeconds(60))).orElseThrow();
        assertThat(cancelled.status().name()).isEqualTo("CANCELLED");

        Subscription second = newSubscription(TENANT, plan.id());
        assertThat(second.id())
                .as("取消后必须能重新订阅 —— 否则用户取消一次就再也订不了")
                .isNotEqualTo(first.id());
    }

    @Test
    @DisplayName("⚠️ 2146 同渠道同 external_id → 409（支付幂等键）")
    void 外部流水号唯一() {
        Plan plan = newPlan();
        Subscription subscription = newSubscription(TENANT, plan.id());
        Invoice invoice = newOpenInvoice(TENANT, subscription.id());
        String externalId = "MANUAL-DUP-" + System.nanoTime();

        paymentStore.insert(Payment.create(invoice, ProviderCode.MANUAL, externalId, NOW));
        // ⚠️ 本用例**唯一**一次数据库级失败
        assertThatThrownBy(() -> paymentStore.insert(
                        Payment.create(invoice, ProviderCode.MANUAL, externalId, NOW)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_PAYMENT_DUPLICATE));
    }

    @Test
    @DisplayName("⚠️ 2147 同订阅同周期重复出账 → DuplicateKeyException（由应用层接住）")
    void 同周期唯一() {
        Plan plan = newPlan();
        Subscription subscription = newSubscription(TENANT, plan.id());
        newOpenInvoice(TENANT, subscription.id());

        // ⚠️ 仓储**故意不翻译**这个异常：应用层要接住它并返回「已有那张」（01 D2108）
        assertThatThrownBy(() -> newOpenInvoice(TENANT, subscription.id()))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("⚠️ 2148 乐观锁：过期 version → 0 行")
    void 乐观锁() {
        Plan plan = newPlan();
        Subscription subscription = newSubscription(TENANT, plan.id());
        Subscription renamed = subscription.cancel(NOW.plusSeconds(10));
        Subscription first = subscriptionStore.updateWithVersion(renamed).orElseThrow();
        assertThat(first.version()).isEqualTo(1L);
        assertThat(subscriptionStore.updateWithVersion(renamed)).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 2149 跨租户读不到（订阅 / 账单 / 支付 / 退款）")
    void 跨租户隔离() {
        Plan plan = newPlan();
        Subscription subscription = newSubscription(TENANT, plan.id());
        Invoice invoice = newOpenInvoice(TENANT, subscription.id());
        Payment payment = paymentStore.insert(Payment.create(
                invoice, ProviderCode.MANUAL, "MANUAL-ISO-" + System.nanoTime(), NOW));
        Payment confirmed = paymentStore.updateWithVersion(payment.confirm(NOW)).orElseThrow();
        Refund refund = refundStore.insert(Refund.create(confirmed, 100L, 0L, "退", NOW));

        long other = TENANT + 1;
        assertThat(subscriptionStore.findById(other, subscription.id())).isEmpty();
        assertThat(invoiceStore.findById(other, invoice.id())).isEmpty();
        assertThat(paymentStore.findById(other, payment.id())).isEmpty();
        assertThat(refundStore.findById(other, refund.id())).isEmpty();
    }

    @Test
    @DisplayName("⚠️ 退款累计读侧：PENDING + SUCCEEDED 占额度，FAILED 不占")
    void 退款累计读侧() {
        Plan plan = newPlan();
        Subscription subscription = newSubscription(TENANT, plan.id());
        Invoice invoice = newOpenInvoice(TENANT, subscription.id());
        Payment payment = paymentStore.insert(Payment.create(
                invoice, ProviderCode.MANUAL, "MANUAL-SUM-" + System.nanoTime(), NOW));
        Payment confirmed = paymentStore.updateWithVersion(payment.confirm(NOW)).orElseThrow();

        Refund succeeded = refundStore.insert(Refund.create(confirmed, 300L, 0L, "第一次", NOW));
        refundStore.updateWithVersion(succeeded.confirm(NOW)).orElseThrow();
        // 一笔失败的退款**不占**额度（钱没出去，额度要还回去）
        Refund failed = refundStore.insert(Refund.create(confirmed, 500L, 300L, "第二次", NOW));
        refundStore.updateWithVersion(failed.fail("渠道拒绝", NOW)).orElseThrow();
        // ⚠️ 一笔**在途**的退款**要占**额度 —— 这正是旧版（只算 SUCCEEDED）的漏口：
        //    两笔 PENDING 各自都能过「累计 ≤ 支付额」，之后都确认 → 退的钱多于收的钱。
        refundStore.insert(Refund.create(confirmed, 200L, 300L, "第三次（在途）", NOW));

        assertThat(refundStore.sumReservedByPayment(TENANT, confirmed.id()))
                .as("300（已成功）+ 200（在途）= 500；失败的 500 不计")
                .isEqualTo(500L);
    }
}
