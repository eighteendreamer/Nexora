package com.nexora.billing.adapter.output.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.port.PaymentIntent;
import com.nexora.billing.domain.port.PaymentRequest;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 支付渠道端口（{@code MANUAL} 实现与注册表）。
 *
 * <h2>⚠️ 三条断言值得说</h2>
 * <ol>
 *   <li><b>流水号每次都不同</b>：不靠 {@code uk_payment_external} 来产生唯一值；</li>
 *   <li><b>缺渠道 → 502</b>（平台侧问题，不是 400）；</li>
 *   <li>⚠️ <b>重复 code → 构造期就炸</b>：两个实现声明同一渠道会静默只命中一个。</li>
 * </ol>
 */
@DisplayName("PaymentProvider：MANUAL 实现 / 注册表 / 缺渠道 502 / 重复 code")
class PaymentProviderTest {

    private static final PaymentRequest REQUEST = new PaymentRequest(7L, 12L, 9900L, "CNY");

    @Test
    @DisplayName("MANUAL：流水号带 MANUAL- 前缀且每次不同")
    void 流水号形状() {
        ManualPaymentProvider provider = new ManualPaymentProvider();
        PaymentIntent first = provider.create(REQUEST);
        PaymentIntent second = provider.create(REQUEST);

        assertThat(first.externalId()).startsWith("MANUAL-");
        assertThat(first.externalId()).hasSize("MANUAL-".length() + 32);
        assertThat(first.externalId())
                .as("⚠️ 不能靠唯一索引来产生唯一值 —— 同秒两次发起必须自己就不撞")
                .isNotEqualTo(second.externalId());
        assertThat(first.redirectUrl()).as("线下付款没有跳转").isNull();
    }

    @Test
    @DisplayName("MANUAL：确认恒成功（真正的确认是人在页面点的）")
    void 确认恒成功() {
        assertThat(new ManualPaymentProvider().confirm("MANUAL-ABC").succeeded()).isTrue();
    }

    @Test
    @DisplayName("注册表：收录 MANUAL；未接入的渠道 → 502")
    void 缺渠道502() {
        PaymentProviderRegistry registry =
                new PaymentProviderRegistry(List.of(new ManualPaymentProvider()));
        assertThat(registry.available()).containsExactly(ProviderCode.MANUAL);
        assertThat(registry.require(ProviderCode.MANUAL).code()).isEqualTo(ProviderCode.MANUAL);

        assertThatThrownBy(() -> registry.require(ProviderCode.STRIPE))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_PROVIDER_UNAVAILABLE));
    }

    @Test
    @DisplayName("⚠️ 两个实现声明同一个 code → 构造期就炸（不静默覆盖）")
    void 重复渠道拒绝() {
        ManualPaymentProvider first = new ManualPaymentProvider();
        ManualPaymentProvider second = new ManualPaymentProvider();
        assertThatThrownBy(() -> new PaymentProviderRegistry(List.of(first, second)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("有两个实现");
    }
}
