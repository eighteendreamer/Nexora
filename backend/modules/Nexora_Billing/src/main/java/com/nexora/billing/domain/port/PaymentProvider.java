package com.nexora.billing.domain.port;

import com.nexora.billing.domain.model.ProviderCode;

/**
 * 支付渠道<b>端口</b>（{@code 01} D2103 —— §31 的 {@code PaymentProvider} 接口）。
 *
 * <h2>⚠️⚠️ v1 只有一个实现（{@code MANUAL}）</h2>
 * <p>Stripe / 支付宝 / 微信 / PayPal **不实现**（{@code 00} §三：无凭据、且「调不通的适配器」
 * 会让「支付失败」与「配置缺失」在日志里长得一样）。接真渠道时<b>只加一个实现类</b>，
 * 领域层零改动（{@code 01} D2104）。
 *
 * <h2>⚠️ 端口刻意<b>不</b>暴露「跳过校验 / 强制成功」</h2>
 * <p>否则「测试用强制成功」会在生产里被调用（{@code MEMORY.md} 4.17：端口把复杂性收敛成一种形状）。
 *
 * <h2>⚠️ 实现必须是 {@code @Component}</h2>
 * <p>{@code PaymentProviderRegistry} 靠注入的 {@code List<PaymentProvider>} 自动收录 ——
 * 不需要改注册表就能加渠道，但也因此**加渠道不会报错**（`09` 的架构守卫会数实现个数）。
 */
public interface PaymentProvider {

    /**
     * 渠道标识（⚠️ 仓储按它查「这个渠道有多少笔待确认」—— 不能从类名反推）。
     *
     * @return 渠道
     */
    ProviderCode code();

    /**
     * 发起支付。
     *
     * @param request 请求
     * @return 结果（含渠道流水号）
     */
    PaymentIntent create(PaymentRequest request);

    /**
     * 确认支付（回调或主动查）。
     *
     * @param externalId 渠道流水号
     * @return 结果
     */
    PaymentResult confirm(String externalId);
}
