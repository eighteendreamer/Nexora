package com.nexora.billing.application;

import java.time.Instant;

/**
 * 本模块的请求体（{@code 04} §三 的落点）。
 *
 * <p>⚠️ {@code confirmed} 一律 {@link Boolean}：缺字段 = {@code null} = 未确认 → 428，
 * 而不是拆箱 NPE → 500（{@code CommandSupport.requireConfirmed} 的注释）。
 */
public final class BillingRequests {

    private BillingRequests() {
    }

    /**
     * 建商品。
     *
     * @param code        编码
     * @param name        名字
     * @param description 描述（可空）
     * @param confirmed   二次确认
     */
    public record SaveProduct(String code, String name, String description, Boolean confirmed) {
    }

    /**
     * 建套餐。
     *
     * @param productId     商品
     * @param code          编码
     * @param name          名字
     * @param description   描述（可空）
     * @param priceMinor    价格（最小单位）
     * @param currency      币种
     * @param billingPeriod `MONTH` / `YEAR`
     * @param trialDays     试用天数（可空）
     * @param confirmed     二次确认
     */
    @SuppressWarnings("ParameterNumber")
    public record SavePlan(
            Long productId,
            String code,
            String name,
            String description,
            Long priceMinor,
            String currency,
            String billingPeriod,
            Integer trialDays,
            Boolean confirmed) {
    }

    /**
     * 改套餐（⚠️ <b>没有价格字段</b> —— 带价即 409）。
     *
     * @param name        新名字（可空）
     * @param description 新描述（可空）
     * @param enabled     启用态（可空）
     * @param version     期望版本
     * @param confirmed   二次确认
     */
    public record UpdatePlan(
            String name,
            String description,
            Boolean enabled,
            Long version,
            Boolean confirmed,
            /**
             * ⚠️ 三个价格字段**只用于拒绝**（{@code 04} §2.1：带价即 409），不参与更新。
             *
             * <p>为什么要声明它们：若不声明，Jackson 会**静默忽略** —— 前端会以为改价成功了。
             * 声明出来才能显式拒绝。
             */
            Long priceMinor,
            String currency,
            String billingPeriod) {

        /**
         * 是否试图改价（三选一非空即算）。
         *
         * @return {@code true} 表示请求里带了价格类字段
         */
        public boolean touchesPrice() {
            return priceMinor != null || currency != null || billingPeriod != null;
        }
    }

    /**
     * 建订阅。
     *
     * @param planId    套餐
     * @param confirmed 二次确认
     */
    public record SaveSubscription(Long planId, Boolean confirmed) {
    }

    /**
     * 改订阅。
     *
     * @param action    `CHANGE_PLAN` / `CANCEL` / `EXPIRE`
     * @param newPlanId 新套餐（仅改订）
     * @param version   期望版本
     * @param confirmed 二次确认
     */
    public record UpdateSubscription(String action, Long newPlanId, Long version, Boolean confirmed) {
    }

    /**
     * 出账（⚠️ 只有 {@code confirmed} —— 账期取订阅的当前周期，不接受调用方传）。
     *
     * <p>⚠️ 为什么单独一个 record 而不是复用 {@link UpdateInvoice}：后者的
     * {@code action}/{@code version} 在出账里<b>没有意义</b>（出账不作用于已有账单，
     * 也没有乐观锁 —— 幂等靠「同周期唯一索引」）。复用会让前端以为要传 version。
     *
     * @param confirmed 二次确认
     */
    public record IssueInvoice(Boolean confirmed) {
    }

    /**
     * 改账单状态。
     *
     * @param action    `OPEN` / `VOID`
     * @param version   期望版本
     * @param confirmed 二次确认
     */
    public record UpdateInvoice(String action, Long version, Boolean confirmed) {
    }

    /**
     * 用券。
     *
     * @param code      券码
     * @param version   期望版本
     * @param confirmed 二次确认
     */
    public record ApplyCoupon(String code, Long version, Boolean confirmed) {
    }

    /**
     * 发起支付。
     *
     * @param provider  渠道（可空 → `MANUAL`）
     * @param confirmed 二次确认
     */
    public record CreatePayment(String provider, Boolean confirmed) {
    }

    /**
     * 改支付状态。
     *
     * @param action    `CONFIRM` / `FAIL` / `CANCEL`
     * @param reason    失败原因（`FAIL` 必填）
     * @param confirmed 二次确认
     */
    public record UpdatePayment(String action, String reason, Boolean confirmed) {
    }

    /**
     * 发起退款。
     *
     * @param amountMinor 退款额
     * @param reason      理由
     * @param confirmed   二次确认
     */
    public record CreateRefund(Long amountMinor, String reason, Boolean confirmed) {
    }

    /**
     * 改退款状态。
     *
     * @param action    `CONFIRM` / `FAIL`
     * @param reason    失败原因（`FAIL` 必填）
     * @param confirmed 二次确认
     */
    public record UpdateRefund(String action, String reason, Boolean confirmed) {
    }

    /**
     * 建优惠券。
     *
     * @param code             券码
     * @param discountType     `FIXED` / `PERCENT`
     * @param discountValue    值
     * @param maxDiscountMinor 封顶（可空）
     * @param validFrom        生效
     * @param validTo          失效
     * @param maxRedemptions   总量（可空）
     * @param confirmed        二次确认
     */
    @SuppressWarnings("ParameterNumber")
    public record SaveCoupon(
            String code,
            String discountType,
            Long discountValue,
            Long maxDiscountMinor,
            Instant validFrom,
            Instant validTo,
            Integer maxRedemptions,
            Boolean confirmed) {
    }

    /**
     * 记一条用量。
     *
     * @param metric     指标
     * @param quantity   数量
     * @param occurredAt 发生时间（可空 → 现在）
     */
    public record RecordUsage(String metric, Long quantity, Instant occurredAt) {
    }
}
