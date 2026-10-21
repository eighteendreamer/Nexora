package com.nexora.billing.application;

import com.nexora.billing.domain.model.Coupon;
import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceLine;
import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Product;
import com.nexora.billing.domain.model.Refund;
import com.nexora.billing.domain.model.Subscription;
import com.nexora.billing.domain.model.UsageRecord;
import java.time.Instant;
import java.util.List;

/**
 * 本模块的对外视图（{@code 04} 的响应形状）。
 *
 * <p>⚠️ 与 M18 的 {@code ReportViews} 同一取舍：集中一处、控制器直接返回（不再套 DTO），
 * 因为它们**已经是 transport-shaped**，再套一层就是 10 个只有 {@code from()} 的空壳类。
 *
 * <p>⚠️ 金额字段一律<b>最小货币单位</b> + 币种（{@code 01} D2102）——
 * 换算成「元」是**前端展示层**的事（`07` §4.3：按币种小数位，不硬编码 ÷100）。
 */
public final class BillingViews {

    private BillingViews() {
    }

    /**
     * 商品视图。
     *
     * @param id          标识
     * @param code        编码
     * @param name        名字
     * @param description 描述（可空）
     * @param enabled     启用态
     * @param version     版本
     */
    public record ProductView(
            long id, String code, String name, String description, boolean enabled, long version) {

        /**
         * 装配。
         *
         * @param product 聚合
         * @return 视图
         */
        public static ProductView of(Product product) {
            return new ProductView(
                    product.id(), product.code(), product.name(), product.description(),
                    product.enabled(), product.version());
        }
    }

    /**
     * 套餐视图（⚠️ 价格建后不可改 —— 前端编辑框里价格只读）。
     *
     * @param id            标识
     * @param productId     商品
     * @param code          编码
     * @param name          名字
     * @param description   描述（可空）
     * @param priceMinor    价格（最小单位）
     * @param currency      币种
     * @param billingPeriod 周期
     * @param trialDays     试用天数
     * @param enabled       启用态
     * @param version       版本
     */
    @SuppressWarnings("ParameterNumber")
    public record PlanView(
            long id,
            long productId,
            String code,
            String name,
            String description,
            long priceMinor,
            String currency,
            String billingPeriod,
            int trialDays,
            boolean enabled,
            long version) {

        /**
         * 装配。
         *
         * @param plan 聚合
         * @return 视图
         */
        public static PlanView of(Plan plan) {
            return new PlanView(
                    plan.id(), plan.productId(), plan.code(), plan.name(), plan.description(),
                    plan.price().amountMinor(), plan.price().currency(), plan.period().name(),
                    plan.trialDays(), plan.enabled(), plan.version());
        }
    }

    /**
     * 订阅视图。
     *
     * @param id                 标识
     * @param planId             套餐
     * @param status             状态
     * @param startedAt          开始
     * @param currentPeriodStart 当前周期开始
     * @param currentPeriodEnd   当前周期结束
     * @param trialEndsAt        试用结束（可空）
     * @param cancelledAt        取消时刻（可空）
     * @param expiredAt          到期时刻（可空）
     * @param version            版本
     */
    @SuppressWarnings("ParameterNumber")
    public record SubscriptionView(
            long id,
            long planId,
            String status,
            Instant startedAt,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant trialEndsAt,
            Instant cancelledAt,
            Instant expiredAt,
            long version) {

        /**
         * 装配。
         *
         * @param subscription 聚合
         * @return 视图
         */
        public static SubscriptionView of(Subscription subscription) {
            return new SubscriptionView(
                    subscription.id(), subscription.planId(), subscription.status().name(),
                    subscription.startedAt(), subscription.currentPeriodStart(),
                    subscription.currentPeriodEnd(), subscription.trialEndsAt(),
                    subscription.cancelledAt(), subscription.expiredAt(), subscription.version());
        }
    }

    /**
     * 账单视图。
     *
     * @param id             标识
     * @param subscriptionId 订阅
     * @param status         状态
     * @param currency       币种
     * @param subtotalMinor  小计
     * @param discountMinor  折扣
     * @param totalMinor     应付
     * @param lines          明细
     * @param couponId       券（可空）
     * @param periodStart    账期开始
     * @param periodEnd      账期结束
     * @param dueAt          到期日（可空）
     * @param paidAt         付款时刻（可空）
     * @param version        版本
     */
    @SuppressWarnings("ParameterNumber")
    public record InvoiceView(
            long id,
            long subscriptionId,
            String status,
            String currency,
            long subtotalMinor,
            long discountMinor,
            long totalMinor,
            List<InvoiceLine> lines,
            Long couponId,
            Instant periodStart,
            Instant periodEnd,
            Instant dueAt,
            Instant paidAt,
            long version) {

        /**
         * 装配。
         *
         * @param invoice 聚合
         * @return 视图
         */
        public static InvoiceView of(Invoice invoice) {
            return new InvoiceView(
                    invoice.id(), invoice.subscriptionId(), invoice.status().name(),
                    invoice.subtotal().currency(), invoice.subtotal().amountMinor(),
                    invoice.discount().amountMinor(), invoice.total().amountMinor(),
                    invoice.lines(), invoice.couponId(), invoice.periodStart(),
                    invoice.periodEnd(), invoice.dueAt(), invoice.paidAt(), invoice.version());
        }
    }

    /**
     * 支付视图。
     *
     * @param id            标识
     * @param invoiceId     账单
     * @param provider      渠道
     * @param externalId    外部流水号
     * @param amountMinor   金额
     * @param currency      币种
     * @param status        状态
     * @param confirmedAt   确认时刻（可空）
     * @param failedReason  失败原因（可空）
     * @param version       版本
     */
    @SuppressWarnings("ParameterNumber")
    public record PaymentView(
            long id,
            long invoiceId,
            String provider,
            String externalId,
            long amountMinor,
            String currency,
            String status,
            Instant confirmedAt,
            String failedReason,
            long version) {

        /**
         * 装配。
         *
         * @param payment 聚合
         * @return 视图
         */
        public static PaymentView of(Payment payment) {
            return new PaymentView(
                    payment.id(), payment.invoiceId(), payment.provider().name(),
                    payment.externalId(), payment.amount().amountMinor(),
                    payment.amount().currency(), payment.status().name(), payment.confirmedAt(),
                    payment.failedReason(), payment.version());
        }
    }

    /**
     * 退款视图。
     *
     * @param id           标识
     * @param paymentId    支付
     * @param amountMinor  金额
     * @param currency     币种
     * @param status       状态
     * @param reason       理由
     * @param confirmedAt  确认时刻（可空）
     * @param version      版本
     */
    @SuppressWarnings("ParameterNumber")
    public record RefundView(
            long id,
            long paymentId,
            long amountMinor,
            String currency,
            String status,
            String reason,
            Instant confirmedAt,
            long version) {

        /**
         * 装配。
         *
         * @param refund 聚合
         * @return 视图
         */
        public static RefundView of(Refund refund) {
            return new RefundView(
                    refund.id(), refund.paymentId(), refund.amount().amountMinor(),
                    refund.amount().currency(), refund.status().name(), refund.reason(),
                    refund.confirmedAt(), refund.version());
        }
    }

    /**
     * 优惠券视图。
     *
     * @param id            标识
     * @param code          编码
     * @param discountType  类型
     * @param discountValue 值（FIXED 最小单位 / PERCENT 万分比）
     * @param validFrom     生效
     * @param validTo       失效
     * @param redeemedCount 已兑
     * @param maxRedemptions 总量（可空）
     * @param enabled       启用态
     */
    @SuppressWarnings("ParameterNumber")
    public record CouponView(
            long id,
            String code,
            String discountType,
            long discountValue,
            Instant validFrom,
            Instant validTo,
            int redeemedCount,
            Integer maxRedemptions,
            boolean enabled) {

        /**
         * 装配。
         *
         * @param coupon 聚合
         * @return 视图
         */
        public static CouponView of(Coupon coupon) {
            return new CouponView(
                    coupon.id(), coupon.code(), coupon.discountType().name(),
                    coupon.discountValue(), coupon.validFrom(), coupon.validTo(),
                    coupon.redeemedCount(), coupon.maxRedemptions(), coupon.enabled());
        }
    }

    /**
     * 用量记录视图（⚠️ <b>只记不扣</b>，{@code 01} D2109 —— v1 不参与出账）。
     *
     * @param id         标识
     * @param metric     指标
     * @param quantity   数量
     * @param occurredAt 业务发生时间（不是入库时间）
     */
    public record UsageView(long id, String metric, long quantity, Instant occurredAt) {

        /**
         * 装配。
         *
         * @param record 记录
         * @return 视图
         */
        public static UsageView of(UsageRecord record) {
            return new UsageView(
                    record.id(), record.metric(), record.quantity(), record.occurredAt());
        }
    }

    /**
     * 限额（{@code 04} §2.6 —— 前端表单不要硬编码上限）。
     *
     * @param maxTrialDays 试用天数上限
     * @param maxGraceDays 宽限期上限
     * @param pageMaxSize  分页上限
     */
    public record LimitsView(int maxTrialDays, int maxGraceDays, int pageMaxSize) {
    }

    /**
     * 出账结果（⚠️ 新出 = 201，已有 = 200 —— 用 {@code created} 区分）。
     *
     * @param invoice 账单
     * @param created {@code true} = 本次新建；{@code false} = 该周期已存在，返回已有的那张
     */
    public record IssueResult(InvoiceView invoice, boolean created) {
    }
}
