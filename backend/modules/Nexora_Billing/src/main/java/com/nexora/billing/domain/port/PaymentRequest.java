package com.nexora.billing.domain.port;

/**
 * 发起支付的请求（端口入参 —— <b>只带渠道需要的信息</b>）。
 *
 * <p>⚠️ 刻意<b>不带</b>账单实体 / 租户上下文对象：端口不该知道本模块的聚合长什么样，
 * 否则接一个新渠道就要跟着领域模型一起改（{@code MEMORY.md} 4.17）。
 *
 * @param tenantId    租户（渠道侧对账用）
 * @param invoiceId   账单（幂等键的一部分）
 * @param amountMinor 金额（最小货币单位）
 * @param currency    币种
 */
public record PaymentRequest(long tenantId, long invoiceId, long amountMinor, String currency) {
}
