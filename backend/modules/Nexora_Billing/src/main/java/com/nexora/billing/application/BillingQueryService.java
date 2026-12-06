package com.nexora.billing.application;

import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceStatus;
import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.Refund;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.billing.domain.repository.CouponStore;
import com.nexora.billing.domain.repository.InvoiceStore;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.billing.domain.repository.RefundStore;
import com.nexora.billing.domain.repository.SubscriptionStore;
import com.nexora.billing.domain.repository.UsageRecordStore;
import com.nexora.billing.infrastructure.BillingSettings;
import com.nexora.core.common.response.PageResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 计费读操作（{@code 04} §2 的 GET 端点）。
 *
 * <h2>⚠️ 「没有订阅」返回 {@code null}，不是 404</h2>
 * <p>新租户没有订阅是**正常状态**（{@code MEMORY.md} 4.5：正常但没数据不做成错误码）。
 * 404 会让前端把它当错误处理，然后给用户看一个红条。
 */
@Component("billingQueryService")
public class BillingQueryService {

    /** 用量默认返回条数（{@code 04} §2.5 #18）。 */
    public static final int DEFAULT_USAGE_LIMIT = 50;

    private final SubscriptionStore subscriptionStore;

    private final InvoiceStore invoiceStore;

    private final PaymentStore paymentStore;

    private final RefundStore refundStore;

    private final CatalogStore catalogStore;

    private final CouponStore couponStore;

    private final UsageRecordStore usageStore;

    private final BillingSettings settings;

    /**
     * 构造。
     *
     * @param subscriptionStore 订阅仓储
     * @param invoiceStore      账单仓储
     * @param paymentStore      支付仓储
     * @param refundStore       退款仓储
     * @param catalogStore      商品/套餐仓储
     * @param couponStore       券仓储
     * @param usageStore        用量仓储
     * @param settings          配置（分页上限）
     */
    public BillingQueryService(
            SubscriptionStore subscriptionStore,
            InvoiceStore invoiceStore,
            PaymentStore paymentStore,
            RefundStore refundStore,
            CatalogStore catalogStore,
            CouponStore couponStore,
            UsageRecordStore usageStore,
            BillingSettings settings) {
        this.subscriptionStore = subscriptionStore;
        this.invoiceStore = invoiceStore;
        this.paymentStore = paymentStore;
        this.refundStore = refundStore;
        this.catalogStore = catalogStore;
        this.couponStore = couponStore;
        this.usageStore = usageStore;
        this.settings = settings;
    }

    /**
     * 当前活跃订阅（⚠️ 没有 → 空，由控制器返回 200 + null）。
     *
     * @param tenantId 租户
     * @return 订阅
     */
    @Transactional(readOnly = true)
    public Optional<BillingViews.SubscriptionView> currentSubscription(long tenantId) {
        return subscriptionStore.findActiveByTenant(tenantId).map(BillingViews.SubscriptionView::of);
    }

    /**
     * 订阅历史（含已取消 / 已到期）。
     *
     * @param tenantId 租户
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<BillingViews.SubscriptionView> subscriptionHistory(
            long tenantId, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
        List<Subscription> items =
                subscriptionStore.findHistory(tenantId, (safePage - 1) * safeSize, safeSize);
        return PageResult.of(
                items.stream().map(BillingViews.SubscriptionView::of).toList(),
                safePage,
                safeSize,
                subscriptionStore.countHistory(tenantId));
    }

    /**
     * 账单分页（全部状态）。
     *
     * @param tenantId 租户
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<BillingViews.InvoiceView> invoices(long tenantId, int page, int pageSize) {
        return invoices(tenantId, null, page, pageSize);
    }

    /**
     * 账单分页（可选按状态过滤）。
     *
     * @param tenantId 租户
     * @param status   账单状态（可空 = 全部）
     * @param page     页码
     * @param pageSize 每页条数
     * @return 分页
     */
    @Transactional(readOnly = true)
    public PageResult<BillingViews.InvoiceView> invoices(
            long tenantId, InvoiceStatus status, int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, pageSize), settings.pageMaxSize(tenantId));
        List<Invoice> items =
                invoiceStore.findPage(tenantId, status, (safePage - 1) * safeSize, safeSize);
        return PageResult.of(
                items.stream().map(BillingViews.InvoiceView::of).toList(),
                safePage,
                safeSize,
                invoiceStore.count(tenantId, status));
    }

    /**
     * 某账单的支付尝试。
     *
     * @param tenantId  租户
     * @param invoiceId 账单
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<BillingViews.PaymentView> payments(long tenantId, long invoiceId) {
        return paymentStore.findByInvoice(tenantId, invoiceId).stream()
                .map(BillingViews.PaymentView::of)
                .toList();
    }

    /**
     * 某支付的退款记录。
     *
     * @param tenantId  租户
     * @param paymentId 支付
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<BillingViews.RefundView> refunds(long tenantId, long paymentId) {
        return refundStore.findByPayment(tenantId, paymentId).stream()
                .map(BillingViews.RefundView::of)
                .toList();
    }

    /**
     * 商品列表（平台级，不分页）。
     *
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<BillingViews.ProductView> products() {
        return catalogStore.findProducts().stream().map(BillingViews.ProductView::of).toList();
    }

    /**
     * 套餐列表。
     *
     * @param productId 商品（可空）
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<BillingViews.PlanView> plans(Long productId) {
        return catalogStore.findPlans(productId).stream().map(BillingViews.PlanView::of).toList();
    }

    /**
     * 券列表（平台级）。
     *
     * @return 列表
     */
    @Transactional(readOnly = true)
    public List<BillingViews.CouponView> coupons() {
        return couponStore.findAll().stream().map(BillingViews.CouponView::of).toList();
    }

    /**
     * 用量记录（⚠️ <b>有界</b>：默认最近 50 条，最多 {@code pageMaxSize}）。
     *
     * <p>⚠️ 为什么不像账单那样分页：用量是<b>高频 append-only</b> 的事实流，
     * 翻到第 100 页没有业务意义（概览页只看「最近发生了什么」）。
     * 需要汇总时应另开聚合端点，而不是让前端把全表拉下来自己加。
     *
     * @param tenantId 租户
     * @param metric   指标（可空 = 全部）
     * @param from     起始（可空）
     * @param to       截止（可空）
     * @param limit    期望条数（可空 → 50）
     * @return 列表（按发生时间倒序）
     */
    @Transactional(readOnly = true)
    public List<BillingViews.UsageView> usages(
            long tenantId, String metric, Instant from, Instant to, Integer limit) {
        int requested = limit == null ? DEFAULT_USAGE_LIMIT : limit;
        int safe = Math.min(Math.max(1, requested), settings.pageMaxSize(tenantId));
        return usageStore.findRecent(tenantId, metric, from, to, safe).stream()
                .map(BillingViews.UsageView::of)
                .toList();
    }

    /**
     * 限额。
     *
     * @param tenantId 租户
     * @return `{maxTrialDays, maxGraceDays, pageMaxSize}`
     */
    public BillingViews.LimitsView limits(long tenantId) {
        return new BillingViews.LimitsView(
                settings.maxTrialDays(tenantId),
                settings.maxGraceDays(tenantId),
                settings.pageMaxSize(tenantId));
    }
}
