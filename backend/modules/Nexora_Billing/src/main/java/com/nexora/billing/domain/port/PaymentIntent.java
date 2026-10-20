package com.nexora.billing.domain.port;

/**
 * 发起支付的结果（端口出参）。
 *
 * @param externalId  渠道侧流水号（⚠️ 本模块拿它做幂等键）
 * @param redirectUrl 跳转地址（可空 —— `MANUAL` 没有跳转；真渠道通常有）
 */
public record PaymentIntent(String externalId, String redirectUrl) {

    /**
     * 构造（校验）。
     *
     * @param externalId  外部流水号
     * @param redirectUrl 跳转地址（可空）
     */
    public PaymentIntent {
        if (externalId == null || externalId.isBlank()) {
            throw new IllegalArgumentException("渠道必须返回外部流水号（幂等键不能为空）");
        }
    }
}
