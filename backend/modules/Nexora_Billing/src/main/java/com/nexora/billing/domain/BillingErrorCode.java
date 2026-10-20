package com.nexora.billing.domain;

import com.nexora.core.common.exception.NexoraError;
import org.springframework.http.HttpStatus;

/**
 * Nexora_Billing 的错误码（{@code 04-api-contract.md} §四 的落点，**恰好 22 个**）。
 *
 * <h2>HTTP 状态的选取原则</h2>
 * <ul>
 *   <li>{@code 400} —— 请求写错了（金额 / 币种 / 退款超额 / 平台租户订阅）；</li>
 *   <li>{@code 404} —— 不存在<strong>或不属于本租户</strong>（⚠️ <strong>刻意不区分</strong>）；</li>
 *   <li>{@code 409} —— 状态冲突（重名 / 状态机 / 价格锁定 / 券不可用 / 幂等键重复）；</li>
 *   <li>{@code 502} —— <strong>平台缺 provider 实现</strong>（用户改不了）。</li>
 * </ul>
 *
 * <h2>⚠️ 不做成错误码的三件事（{@code 02} §十）</h2>
 * <ol>
 *   <li><strong>重复支付回调</strong> → <b>200</b>（渠道看到 409 会继续重试）；</li>
 *   <li><strong>同周期重复出账</strong> → <b>200 + 已有那张</b>；</li>
 *   <li><strong>用量记录 0 条</strong> → 正常。</li>
 * </ol>
 */
public enum BillingErrorCode implements NexoraError {

    // ── 商品 / 套餐（5 码）────────────────────────────────────
    /** 商品不存在。 */
    BILLING_PRODUCT_NOT_FOUND("BILLING_PRODUCT_NOT_FOUND", "商品不存在", HttpStatus.NOT_FOUND),
    /** 商品 code 重名。 */
    BILLING_PRODUCT_NAME_DUPLICATE(
            "BILLING_PRODUCT_NAME_DUPLICATE", "已存在同 code 的商品", HttpStatus.CONFLICT),
    /** 套餐不存在。 */
    BILLING_PLAN_NOT_FOUND("BILLING_PLAN_NOT_FOUND", "套餐不存在", HttpStatus.NOT_FOUND),
    /** 套餐已停用（不能建订阅）。 */
    BILLING_PLAN_DISABLED(
            "BILLING_PLAN_DISABLED", "该套餐已停用（请选一个启用的套餐）", HttpStatus.CONFLICT),
    /** ⚠️ 试图改价（价格建后不可改）。 */
    BILLING_PLAN_PRICE_IMMUTABLE(
            "BILLING_PLAN_PRICE_IMMUTABLE", "套餐价格建后不可改（调价请新建套餐）",
            HttpStatus.CONFLICT),

    // ── 订阅（3 码）───────────────────────────────────────────
    /** 订阅不存在。 */
    BILLING_SUBSCRIPTION_NOT_FOUND(
            "BILLING_SUBSCRIPTION_NOT_FOUND", "订阅不存在", HttpStatus.NOT_FOUND),
    /** 该租户已有活跃订阅。 */
    BILLING_SUBSCRIPTION_EXISTS(
            "BILLING_SUBSCRIPTION_EXISTS", "该租户已有活跃订阅（一个租户至多一个）",
            HttpStatus.CONFLICT),
    /** ⚠️ 非法状态转换（含自转换）。 */
    BILLING_ILLEGAL_TRANSITION(
            "BILLING_ILLEGAL_TRANSITION", "当前状态不允许这个操作", HttpStatus.CONFLICT),

    // ── 账单（2 码）───────────────────────────────────────────
    /** 账单不存在。 */
    BILLING_INVOICE_NOT_FOUND("BILLING_INVOICE_NOT_FOUND", "账单不存在", HttpStatus.NOT_FOUND),
    /** 账单不在可收款状态（DRAFT / PAID / VOID）。 */
    BILLING_INVOICE_NOT_OPEN(
            "BILLING_INVOICE_NOT_OPEN", "该账单不在可收款状态（需要先开单）", HttpStatus.CONFLICT),

    // ── 支付 / 退款（5 码）────────────────────────────────────
    /** 支付不存在。 */
    BILLING_PAYMENT_NOT_FOUND("BILLING_PAYMENT_NOT_FOUND", "支付记录不存在", HttpStatus.NOT_FOUND),
    /** 同渠道同外部 id 已存在（幂等键重复）。 */
    BILLING_PAYMENT_DUPLICATE(
            "BILLING_PAYMENT_DUPLICATE", "该渠道的这个外部流水号已存在", HttpStatus.CONFLICT),
    /** ⚠️ 渠道实现不可用（平台侧问题）。 */
    BILLING_PROVIDER_UNAVAILABLE(
            "BILLING_PROVIDER_UNAVAILABLE", "该支付渠道当前不可用（平台侧问题，请联系管理员）",
            HttpStatus.BAD_GATEWAY),
    /** 退款记录不存在。 */
    BILLING_REFUND_NOT_FOUND("BILLING_REFUND_NOT_FOUND", "退款记录不存在", HttpStatus.NOT_FOUND),
    /** ⚠️ 退款累计超过已付金额。 */
    BILLING_REFUND_EXCEEDS_PAID(
            "BILLING_REFUND_EXCEEDS_PAID", "退款金额超过已付金额（按累计计算）",
            HttpStatus.BAD_REQUEST),

    // ── 优惠券（4 码）─────────────────────────────────────────
    /** 券不存在。 */
    BILLING_COUPON_NOT_FOUND("BILLING_COUPON_NOT_FOUND", "优惠券不存在", HttpStatus.NOT_FOUND),
    /** 券不在有效期内。 */
    BILLING_COUPON_EXPIRED("BILLING_COUPON_EXPIRED", "优惠券不在有效期内", HttpStatus.CONFLICT),
    /** 券已发完。 */
    BILLING_COUPON_EXHAUSTED(
            "BILLING_COUPON_EXHAUSTED", "优惠券已发完", HttpStatus.CONFLICT),
    /** 同一张券在同一张账单上已用过。 */
    BILLING_COUPON_ALREADY_REDEEMED(
            "BILLING_COUPON_ALREADY_REDEEMED", "该券已在这张账单上使用过", HttpStatus.CONFLICT),

    // ── 形状（3 码）───────────────────────────────────────────
    /** 金额 / 百分比 / 周期形状非法。 */
    BILLING_AMOUNT_INVALID(
            "BILLING_AMOUNT_INVALID", "金额或折扣配置不合法（金额非负、百分比 0–10000 万分比）",
            HttpStatus.BAD_REQUEST),
    /** ⚠️ 跨对象运算的币种不一致。 */
    BILLING_CURRENCY_MISMATCH(
            "BILLING_CURRENCY_MISMATCH", "币种不一致（不能跨币种运算）", HttpStatus.BAD_REQUEST),
    /** 平台租户（0）不能订阅。 */
    BILLING_TENANT_NOT_BILLABLE(
            "BILLING_TENANT_NOT_BILLABLE", "平台租户不参与订阅计费", HttpStatus.BAD_REQUEST),
    /**
     * 乐观锁冲突（{@code 04} §一 的 {@code version} 不匹配）。
     *
     * <p>⚠️ <b>实现期补充（2026-10-20）</b>：{@code 02} §十 的 22 个码里<b>漏了这一个</b> ——
     * 最初我把版本冲突借用了 {@code BILLING_AMOUNT_INVALID}（400），那是错的：
     * 「金额不合法」与「数据被别人改了」是两件事，前者是用户填错、后者是刷新重试。
     * → 补为第 <b>23</b> 个码（{@code 02}/{@code 04} 已回写）。
     */
    BILLING_VERSION_CONFLICT(
            "BILLING_VERSION_CONFLICT", "数据已被他人修改（刷新后重试）", HttpStatus.CONFLICT);

    private final String code;

    private final String defaultMessage;

    private final HttpStatus httpStatus;

    BillingErrorCode(String code, String defaultMessage, HttpStatus httpStatus) {
        this.code = code;
        this.defaultMessage = defaultMessage;
        this.httpStatus = httpStatus;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return defaultMessage;
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }
}
