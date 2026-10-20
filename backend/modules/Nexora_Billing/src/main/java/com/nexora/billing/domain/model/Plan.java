package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 套餐聚合（{@code 02} §三 —— 商品 + 价格 + 周期 + 试用）。
 *
 * <h2>⚠️⚠️ 价格<b>建后不可改</b>（{@code 01} D2107）</h2>
 * <p>本类<b>没有</b> {@code changePrice} / {@code changeCurrency} / {@code changePeriod} 方法
 * —— 这是<b>形状保证</b>（{@code 09} 有反射守卫），不是「服务层记得别调」。
 *
 * <p>理由：已出的账单引用的是**当时的价**。价格可改，「这张账单为什么是这个金额」
 * 就<b>无法复现</b>。要调价 = 停用旧套餐 + 建新套餐；老订阅保持老价直到改订。
 *
 * <p>⚠️ 改名 / 改描述 / 停用**可以**（它们不改变「收多少钱」）。
 */
public final class Plan {

    /** 试用天数硬上限（与库层 CHECK 同值）。 */
    public static final int HARD_MAX_TRIAL_DAYS = 90;

    private final Long id;
    private final long productId;
    private final String code;
    private final String name;
    private final String description;
    private final Money price;
    private final BillingPeriod period;
    private final int trialDays;
    private final boolean enabled;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Plan(
            Long id,
            long productId,
            String code,
            String name,
            String description,
            Money price,
            BillingPeriod period,
            int trialDays,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.productId = productId;
        this.code = code;
        this.name = name;
        this.description = description;
        this.price = price;
        this.period = period;
        this.trialDays = trialDays;
        this.enabled = enabled;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建套餐。
     *
     * @param productId  商品
     * @param code       编码
     * @param name       名字
     * @param description 描述（可空）
     * @param priceMinor 价格（最小货币单位）
     * @param currency   币种
     * @param period     计费周期
     * @param trialDays  试用天数（`[0, 90]`）
     * @param maxTrialDays 配置的试用上限（只能收紧）
     * @param now        时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Plan create(
            long productId,
            String code,
            String name,
            String description,
            long priceMinor,
            String currency,
            BillingPeriod period,
            Integer trialDays,
            int maxTrialDays,
            Instant now) {
        if (productId <= 0) {
            throw new NexoraException(BillingErrorCode.BILLING_PRODUCT_NOT_FOUND, "必须指定商品");
        }
        if (period == null) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "必须指定计费周期");
        }
        return new Plan(
                null,
                productId,
                code == null ? null : code.trim(),
                name == null ? null : name.trim(),
                description == null || description.isBlank() ? null : description.trim(),
                Money.of(priceMinor, currency),
                period,
                requireTrial(trialDays, maxTrialDays),
                true,
                0L,
                now,
                now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id          标识
     * @param productId   商品
     * @param code        编码
     * @param name        名字
     * @param description 描述
     * @param priceMinor  价格
     * @param currency    币种
     * @param period      周期
     * @param trialDays   试用天数
     * @param enabled     启用态
     * @param version     版本
     * @param createdAt   创建
     * @param updatedAt   更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Plan restore(
            Long id,
            long productId,
            String code,
            String name,
            String description,
            long priceMinor,
            String currency,
            BillingPeriod period,
            int trialDays,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Plan(
                id, productId, code, name, description, Money.of(priceMinor, currency), period,
                trialDays, enabled, version, createdAt, updatedAt);
    }

    /**
     * 改名 / 改描述（⚠️ <b>不能改价</b>）。
     *
     * @param newName        新名字（可空 = 不改）
     * @param newDescription 新描述（可空 = 不改）
     * @param now            时间
     * @return 新实例
     */
    public Plan rename(String newName, String newDescription, Instant now) {
        return new Plan(
                id, productId, code,
                newName == null ? name : newName.trim(),
                newDescription == null ? description : newDescription.trim(),
                price, period, trialDays, enabled, version, createdAt, now);
    }

    /**
     * 启用 / 停用（幂等）。
     *
     * @param target 目标态
     * @param now    时间
     * @return 新实例或自身
     */
    public Plan setEnabled(boolean target, Instant now) {
        if (enabled == target) {
            return this;
        }
        return new Plan(
                id, productId, code, name, description, price, period, trialDays, target, version,
                createdAt, now);
    }

    /**
     * 要求可订阅（建订阅的前置）。
     *
     * @throws NexoraException 已停用（409）
     */
    public void requireSubscribable() {
        if (!enabled) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PLAN_DISABLED, "套餐「" + name + "」已停用");
        }
    }

    private static int requireTrial(Integer trialDays, int maxTrialDays) {
        int value = trialDays == null ? 0 : trialDays;
        int effective = maxTrialDays <= 0
                ? HARD_MAX_TRIAL_DAYS
                : Math.min(maxTrialDays, HARD_MAX_TRIAL_DAYS);
        if (value < 0 || value > effective) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "试用天数必须在 0–" + effective + " 之间，实际：" + value);
        }
        return value;
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 商品 */
    public long productId() {
        return productId;
    }

    /** @return 编码 */
    public String code() {
        return code;
    }

    /** @return 名字 */
    public String name() {
        return name;
    }

    /** @return 描述（可空） */
    public String description() {
        return description;
    }

    /** @return 价格 */
    public Money price() {
        return price;
    }

    /** @return 周期 */
    public BillingPeriod period() {
        return period;
    }

    /** @return 试用天数 */
    public int trialDays() {
        return trialDays;
    }

    /** @return 启用态 */
    public boolean enabled() {
        return enabled;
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
