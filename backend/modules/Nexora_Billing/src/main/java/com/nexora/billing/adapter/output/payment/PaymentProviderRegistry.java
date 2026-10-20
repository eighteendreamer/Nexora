package com.nexora.billing.adapter.output.payment;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.ProviderCode;
import com.nexora.billing.domain.port.PaymentProvider;
import com.nexora.core.common.exception.NexoraException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 渠道实现的收录点（按 {@link PaymentProvider#code()} 建索引）。
 *
 * <h2>⚠️ 缺实现 → 502（不是 400）</h2>
 * <p>「这个渠道平台还没接」是**平台侧问题**，用户改不了（{@code MEMORY.md} 4.5）。
 * 例如有人手调 {@code provider=STRIPE} —— 本模块**不能**假装它可用。
 *
 * <h2>⚠️ 重复 code → 启动期就炸</h2>
 * <p>两个实现声明同一个 {@code code()} 会让「按渠道查」静默只命中一个
 * （{@code MEMORY.md} 2.21③：同名 bean 争用 → 后加入的改名消歧）。
 * 这里在构造器里**显式拒绝**，而不是让它悄悄覆盖。
 */
@Component("paymentProviderRegistry")
public class PaymentProviderRegistry {

    private final Map<ProviderCode, PaymentProvider> providers = new EnumMap<>(ProviderCode.class);

    /**
     * 构造（Spring 注入全部实现）。
     *
     * @param implementations 所有 {@link PaymentProvider} 实现
     * @throws IllegalStateException 两个实现声明了同一个 code
     */
    public PaymentProviderRegistry(List<PaymentProvider> implementations) {
        for (PaymentProvider provider : implementations) {
            PaymentProvider previous = providers.put(provider.code(), provider);
            if (previous != null) {
                throw new IllegalStateException(
                        "渠道 " + provider.code() + " 有两个实现："
                                + previous.getClass().getSimpleName() + " / "
                                + provider.getClass().getSimpleName());
            }
        }
    }

    /**
     * 取渠道实现。
     *
     * @param code 渠道
     * @return 实现
     * @throws NexoraException 平台未接这个渠道（502）
     */
    public PaymentProvider require(ProviderCode code) {
        PaymentProvider provider = providers.get(code);
        if (provider == null) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_PROVIDER_UNAVAILABLE,
                    "渠道 " + code + " 尚未接入（平台当前支持：" + providers.keySet() + "）");
        }
        return provider;
    }

    /**
     * 已接入的渠道（诊断 / 前端展示用）。
     *
     * @return 渠道集合（只读）
     */
    public java.util.Set<ProviderCode> available() {
        return java.util.Collections.unmodifiableSet(providers.keySet());
    }
}
