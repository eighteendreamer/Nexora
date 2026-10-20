package com.nexora.billing.adapter.output.payment;

import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.port.PaymentIntent;
import com.nexora.billing.domain.port.PaymentProvider;
import com.nexora.billing.domain.port.PaymentRequest;
import com.nexora.billing.domain.port.PaymentResult;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 线下付款 + 人工确认（{@code 00} §三 —— <b>v1 唯一的渠道实现</b>）。
 *
 * <h2>⚠️⚠️ 它没有任何外部系统</h2>
 * <p>「发起」只是生成一个本平台的流水号；「确认」直接返回成功 ——
 * 因为真正的确认动作是**人在页面上点的**（`PATCH /billing/payments/{id}`）。
 *
 * <p>⚠️ 因此这个渠道的「确认到账」等于「操作人说收到钱了」（{@code 01} D2112）——
 * 那是本模块<b>唯一</b>能凭空改变「钱已到账」的动作，必须高危 + 审计。
 *
 * <h2>⚠️ 流水号形状：{@code MANUAL-<32 位大写 hex>}</h2>
 * <p>前缀让它在库里一眼可辨（与真渠道的流水号不会混）；用 UUID 去横线保证
 * 「同一秒内多次发起」也不会撞（{@code uk_payment_external} 是最后一道，
 * 但**不该靠它**来产生唯一值）。
 */
@Component("manualPaymentProvider")
public class ManualPaymentProvider implements PaymentProvider {

    /** 流水号前缀。 */
    private static final String PREFIX = "MANUAL-";

    @Override
    public ProviderCode code() {
        return ProviderCode.MANUAL;
    }

    @Override
    public PaymentIntent create(PaymentRequest request) {
        // ⚠️ 没有跳转地址：线下付款不需要用户跳到任何地方
        return new PaymentIntent(
                PREFIX + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT),
                null);
    }

    @Override
    public PaymentResult confirm(String externalId) {
        // ⚠️ 本渠道没有外部系统可问 —— 走到这里说明**人**已经声明收到钱了
        //    （应用层在调用前已写审计）。
        return PaymentResult.ok();
    }
}
