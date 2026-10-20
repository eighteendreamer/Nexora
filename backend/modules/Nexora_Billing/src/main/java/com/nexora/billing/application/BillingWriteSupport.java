package com.nexora.billing.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.billing.domain.BillingErrorCode;
import org.springframework.stereotype.Component;

/**
 * M21 写操作的公共动作载体（照 M14–M18 同款）。
 *
 * <h2>⚠️ 审计动作<b>恰好 6 个</b>（{@code 01} D2112）</h2>
 * <p>架构守卫数这里的常量（单一来源）。
 *
 * <h2>⚠️⚠️ 明细<b>必须写金额</b></h2>
 * <p>账单表只记「已付」，不记「谁点的」—— 审计是本模块<b>唯一</b>能事后回答
 * 「谁把这笔标成已付」的材料（{@code 06} §3.1）。
 */
@Component("billingWriteSupport")
public class BillingWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "billing";

    /** 建 / 改 / 停用商品或套餐（⚠️ 含改价 —— 改卖什么）。 */
    public static final String ACTION_PRODUCT_SAVE = "billing.product.save";

    /** 建订阅 / 改订 / 取消 / 到期。 */
    public static final String ACTION_SUBSCRIPTION_SAVE = "billing.subscription.save";

    /** 出账 / 开单 / 作废 / 用券。 */
    public static final String ACTION_INVOICE_ISSUE = "billing.invoice.issue";

    /** 确认支付（⚠️ `MANUAL` 下等于「我说他付了」）。 */
    public static final String ACTION_PAYMENT_CONFIRM = "billing.payment.confirm";

    /** 发起退款（动钱）。 */
    public static final String ACTION_REFUND_CREATE = "billing.refund.create";

    /** 核销优惠券（折扣是钱）。 */
    public static final String ACTION_COUPON_REDEEM = "billing.coupon.redeem";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布器（Core 端口）
     */
    public BillingWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     动作名（本类常量）
     * @param highRisk   是否高危
     * @param detail     明细（⚠️ 必须含金额与币种；❌ 不含 PII）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(
                BillingErrorCode.BILLING_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验期望版本与当前版本一致。
     *
     * @param clientVersion  请求里的版本（可空）
     * @param currentVersion 当前版本
     */
    public static void requireVersionMatches(Long clientVersion, long currentVersion) {
        if (clientVersion == null || clientVersion != currentVersion) {
            throw concurrent();
        }
    }
}
