package com.nexora.billing.application;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.BillingPeriod;
import com.nexora.billing.domain.model.Coupon;
import com.nexora.billing.domain.model.DiscountType;
import com.nexora.billing.domain.model.Plan;
import com.nexora.billing.domain.model.Product;
import com.nexora.billing.domain.repository.CatalogStore;
import com.nexora.billing.domain.repository.CouponStore;
import com.nexora.billing.infrastructure.BillingSettings;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 商品 / 套餐 / 券的写操作（{@code 04} §2.1 + 券）。
 *
 * <h2>⚠️⚠️ 改套餐<b>带价即拒</b></h2>
 * <p>{@link BillingRequests.UpdatePlan} 里**没有价格字段**；若请求体带了
 * {@code priceMinor} / {@code currency} / {@code billingPeriod}，Jackson 会**忽略**它们
 * —— 而「被忽略」会让前端以为改成功了。
 * → 控制器显式检查原始请求体（{@code 04} §2.1 的说明），这里只负责「改名/描述/启停」。
 */
@Component("billingCatalogCommandService")
public class CatalogCommandService {

    private final CatalogStore catalogStore;

    private final CouponStore couponStore;

    private final BillingSettings settings;

    private final BillingWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param catalogStore 商品/套餐仓储
     * @param couponStore  券仓储
     * @param settings     配置（试用上限）
     * @param writeSupport 写支持
     */
    public CatalogCommandService(
            CatalogStore catalogStore,
            CouponStore couponStore,
            BillingSettings settings,
            BillingWriteSupport writeSupport) {
        this.catalogStore = catalogStore;
        this.couponStore = couponStore;
        this.settings = settings;
        this.writeSupport = writeSupport;
    }

    /**
     * 建商品。
     *
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ code 重复（409）/ 形状非法（400）
     */
    @Transactional
    public BillingViews.ProductView createProduct(
            BillingRequests.SaveProduct request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建商品");
        Product created = catalogStore.insertProduct(
                Product.create(request.code(), request.name(), request.description(), now));
        writeSupport.audit(
                created.id(),
                BillingWriteSupport.ACTION_PRODUCT_SAVE,
                true,
                "新建商品「" + created.code() + "」");
        return BillingViews.ProductView.of(created);
    }

    /**
     * 建套餐。
     *
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 商品不存在（404）/ 形状非法（400）
     */
    @Transactional
    public BillingViews.PlanView createPlan(BillingRequests.SavePlan request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建套餐");
        if (request.productId() == null || request.priceMinor() == null) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "必须指定商品（productId）与价格（priceMinor）");
        }
        Plan created = catalogStore.insertPlan(Plan.create(
                request.productId(),
                request.code(),
                request.name(),
                request.description(),
                request.priceMinor(),
                request.currency(),
                BillingPeriod.parse(request.billingPeriod()),
                request.trialDays(),
                settings.maxTrialDays(0L),
                now));
        writeSupport.audit(
                created.id(),
                BillingWriteSupport.ACTION_PRODUCT_SAVE,
                true,
                "新建套餐「" + created.code() + "」（" + created.price().amountMinor() + " "
                        + created.price().currency() + " / " + created.period()
                        + "，试用 " + created.trialDays() + " 天）");
        return BillingViews.PlanView.of(created);
    }

    /**
     * 改套餐（⚠️ 只能改名 / 描述 / 启停）。
     *
     * @param id      套餐
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 缺 version（400）/ 不存在（404）/ 版本冲突（409）
     */
    @Transactional
    public BillingViews.PlanView updatePlan(
            long id, BillingRequests.UpdatePlan request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "修改套餐");
        // ⚠️ 带价即拒（不是「忽略」）：忽略会让前端以为改价成功了
        if (request.touchesPrice()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PLAN_PRICE_IMMUTABLE,
                    "套餐价格建后不可改（调价请新建套餐）");
        }
        if (request.version() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "修改套餐必须携带 version（乐观锁）");
        }
        Plan current = catalogStore.findPlan(id).orElseThrow(() -> new NexoraException(
                BillingErrorCode.BILLING_PLAN_NOT_FOUND, "套餐不存在"));
        BillingWriteSupport.requireVersionMatches(request.version(), current.version());

        Plan updated = current;
        if (request.name() != null || request.description() != null) {
            updated = updated.rename(request.name(), request.description(), now);
        }
        if (request.enabled() != null) {
            updated = updated.setEnabled(request.enabled(), now);
        }
        Plan persisted = catalogStore.updatePlanWithVersion(updated)
                .orElseThrow(BillingWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                BillingWriteSupport.ACTION_PRODUCT_SAVE,
                true,
                "修改套餐「" + persisted.code() + "」（价格不变 " + persisted.price().amountMinor()
                        + "，启用 " + persisted.enabled() + "）");
        return BillingViews.PlanView.of(persisted);
    }

    /**
     * 建优惠券。
     *
     * @param request 请求
     * @param now     时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 形状非法（400）
     */
    @Transactional
    public BillingViews.CouponView createCoupon(
            BillingRequests.SaveCoupon request, Instant now) {
        CommandSupport.requireConfirmed(request.confirmed(), "新建优惠券");
        if (request.discountValue() == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定折扣值（discountValue）");
        }
        Coupon created = couponStore.insert(Coupon.create(
                request.code(),
                DiscountType.parse(request.discountType()),
                request.discountValue(),
                request.maxDiscountMinor(),
                request.validFrom(),
                request.validTo(),
                request.maxRedemptions(),
                now));
        writeSupport.audit(
                created.id(),
                BillingWriteSupport.ACTION_COUPON_REDEEM,
                true,
                "新建优惠券「" + created.code() + "」（" + created.discountType() + " "
                        + created.discountValue() + "）");
        return BillingViews.CouponView.of(created);
    }
}
