package com.nexora.billing.application;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.Refund;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.billing.domain.repository.RefundStore;
import com.nexora.core.application.CommandSupport;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 退款写操作（{@code 04} §2.5 端点 16）。
 *
 * <h2>⚠️⚠️ 累计校验的读侧在仓储</h2>
 * <p>{@code sumReservedByPayment} 给出「这笔支付已<b>占用</b>了多少退款额度」
 * （{@code PENDING} + {@code SUCCEEDED}）—— 单次不超不代表累计不超（{@code MEMORY.md} 3.6）。
 * ⚠️ 只算 {@code SUCCEEDED} 是**漏的**：两笔 {@code PENDING} 各自都能过校验，
 * 之后都确认 → 退款总额 > 收款总额（本轮由 MockMvc 用例 2166 抓出来的）。
 *
 * <h2>⚠️ v1 的退款也是「人工确认」</h2>
 * <p>没有真渠道，退款同样没有外部系统可问（{@code 00} §三）——
 * {@code CONFIRM} 等于「操作人说钱已退出去了」，与「确认到账」同级敏感。
 */
@Component("billingRefundCommandService")
public class RefundCommandService {

    private final RefundStore refundStore;

    private final PaymentStore paymentStore;

    private final BillingWriteSupport writeSupport;

    /**
     * 构造。
     *
     * @param refundStore  退款仓储
     * @param paymentStore 支付仓储
     * @param writeSupport 写支持
     */
    public RefundCommandService(
            RefundStore refundStore, PaymentStore paymentStore, BillingWriteSupport writeSupport) {
        this.refundStore = refundStore;
        this.paymentStore = paymentStore;
        this.writeSupport = writeSupport;
    }

    /**
     * 发起退款。
     *
     * @param tenantId    租户
     * @param paymentId   支付
     * @param amountMinor 退款额
     * @param reason      理由（必填）
     * @param confirmed   二次确认
     * @param now         时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 支付不存在（404）/ 未成功（400）/ 累计超额（400）
     */
    @Transactional
    public BillingViews.RefundView create(
            long tenantId,
            long paymentId,
            Long amountMinor,
            String reason,
            Boolean confirmed,
            Instant now) {
        CommandSupport.requireConfirmed(confirmed, "发起退款");
        if (amountMinor == null) {
            throw new NexoraException(ErrorCode.BAD_REQUEST, "必须指定退款金额（amountMinor）");
        }
        // ⚠️⚠️ 必须是**带锁的读**：下面这句 `sumReservedByPayment` 是 check-then-act 里的「读」，
        //    不加锁时两个并发退款都读到同一个旧值 → 都能通过校验 → 实测 9900 的支付退出了 11882。
        //    锁加在**支付**这一行（被累计的对象），并且与读累计值在**同一事务**里。
        Payment payment = paymentStore.lockById(tenantId, paymentId).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_PAYMENT_NOT_FOUND, "支付记录不存在"));
        long alreadyRefunded = refundStore.sumReservedByPayment(tenantId, paymentId);
        Refund refund = refundStore.insert(
                Refund.create(payment, amountMinor, alreadyRefunded, reason, now));
        writeSupport.audit(
                refund.id(),
                BillingWriteSupport.ACTION_REFUND_CREATE,
                true,
                "发起退款（支付 " + paymentId + "，" + refund.amount().amountMinor() + " "
                        + refund.amount().currency() + "，已退 " + alreadyRefunded
                        + "，理由：" + refund.reason() + "）");
        return BillingViews.RefundView.of(refund);
    }

    /**
     * 确认 / 标记失败。
     *
     * @param tenantId  租户
     * @param id        退款
     * @param action    `CONFIRM` / `FAIL`
     * @param reason    失败原因（`FAIL` 必填）
     * @param confirmed 二次确认
     * @param now       时间
     * @return 视图
     * @throws NexoraException 缺确认（428）/ 不存在（404）/ 非法转换（409）
     */
    @Transactional
    public BillingViews.RefundView update(
            long tenantId, long id, String action, String reason, Boolean confirmed, Instant now) {
        CommandSupport.requireConfirmed(confirmed, "修改退款状态");
        Refund current = refundStore.findById(tenantId, id).orElseThrow(
                () -> new NexoraException(
                        BillingErrorCode.BILLING_REFUND_NOT_FOUND, "退款记录不存在"));
        String normalized = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        Refund updated = switch (normalized) {
            case "CONFIRM" -> current.confirm(now);
            case "FAIL" -> current.fail(reason, now);
            default -> throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "action 只能是 CONFIRM / FAIL，实际：" + action);
        };
        Refund persisted = refundStore.updateWithVersion(updated)
                .orElseThrow(BillingWriteSupport::concurrent);
        writeSupport.audit(
                persisted.id(),
                BillingWriteSupport.ACTION_REFUND_CREATE,
                true,
                "退款 " + normalized + "（" + current.status() + " → " + persisted.status()
                        + "，" + persisted.amount().amountMinor() + " "
                        + persisted.amount().currency() + "）");
        return BillingViews.RefundView.of(persisted);
    }
}
