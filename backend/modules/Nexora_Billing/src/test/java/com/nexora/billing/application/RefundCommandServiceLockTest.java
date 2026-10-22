package com.nexora.billing.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nexora.billing.domain.model.Payment;
import com.nexora.billing.domain.model.PaymentStatus;
import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.model.Refund;
import com.nexora.billing.domain.repository.PaymentStore;
import com.nexora.billing.domain.repository.RefundStore;
import com.nexora.core.audit.AuditEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 退款创建必须走<strong>带锁的读</strong>（{@link PaymentStore#lockById}）。
 *
 * <h2>⚠️⚠️ 它守的是一次真实的超额退款（2026-10-22 并发冒烟实测）</h2>
 * <p>现场：在 <strong>9900</strong> 的支付上并发发起两笔 <strong>5941</strong> 的退款，
 * 两笔都返回 201 —— 库里合计退了 <strong>11882</strong>（120%）。
 *
 * <p>根因：`create` 是 check-then-act ——
 * 「已占用 + 本次 ≤ 已付」里的「已占用」由 {@code sumReservedByPayment} <strong>读出来</strong>，
 * 两个并发请求读到同一个旧值（0），于是都能通过校验。普通的 {@code findById} 不加锁，
 * 两段事务可以完全交错。
 *
 * <p>修法：把「读支付 → 读已占用 → 校验 → 插入」串行化在<strong>支付那一行</strong>上
 * （{@code SELECT … FOR UPDATE}）。
 *
 * <h2>为什么用单测守而不是只靠并发脚本</h2>
 * <p>并发脚本能证明「现在是对的」，但它跑在真实环境里、代价高；
 * 这条单测证明的是<strong>机制还在</strong> —— 一旦有人把 {@code lockById} 换回
 * {@code findById}（很自然的重构），它会立刻红，而不必等到某天线上多退了一笔钱。
 */
class RefundCommandServiceLockTest {

    private static final long TENANT = 1L;
    private static final long PAYMENT_ID = 2L;

    private final List<AuditEvent> audits = new ArrayList<>();
    private final PaymentStore paymentStore = mock(PaymentStore.class);
    private final RefundStore refundStore = mock(RefundStore.class);

    private final RefundCommandService service = new RefundCommandService(
            refundStore, paymentStore, new BillingWriteSupport(audits::add));

    private static Payment payment() {
        Instant now = Instant.now();
        return Payment.restore(
                PAYMENT_ID, TENANT, 1L, ProviderCode.MANUAL, "ext-1", "CNY", 9900L,
                PaymentStatus.SUCCEEDED, now, null, 0L, now, now);
    }

    @Test
    @DisplayName("⚠️ 退款创建用 lockById（行锁），不用 findById —— 否则累计校验在并发下失效")
    void 退款创建必须加行锁() {
        when(paymentStore.lockById(TENANT, PAYMENT_ID)).thenReturn(Optional.of(payment()));
        when(refundStore.sumReservedByPayment(TENANT, PAYMENT_ID)).thenReturn(0L);
        // 真实仓储的 insert 会回填主键；mock 也要回填，否则 audit 里拆箱 null 会 NPE
        when(refundStore.insert(any())).thenAnswer(invocation -> {
            Refund draft = invocation.getArgument(0);
            return Refund.restore(
                    99L, draft.tenantId(), draft.paymentId(), draft.amount().currency(),
                    draft.amount().amountMinor(), draft.status(), draft.reason(),
                    draft.confirmedAt(), null, draft.version(),
                    draft.createdAt(), draft.updatedAt());
        });

        BillingViews.RefundView view = service.create(
                TENANT, PAYMENT_ID, 6000L, "并发冒烟", true, Instant.now());

        verify(paymentStore).lockById(TENANT, PAYMENT_ID);
        verify(paymentStore, never()).findById(anyLong(), anyLong());
        assertThat(view.amountMinor()).isEqualTo(6000L);
        assertThat(audits).as("退款是高危动作，必须留痕").hasSize(1);
    }
}
