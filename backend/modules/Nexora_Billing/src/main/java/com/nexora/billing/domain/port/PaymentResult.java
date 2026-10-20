package com.nexora.billing.domain.port;

/**
 * 确认支付的结果（端口出参）。
 *
 * @param succeeded     是否成功
 * @param failureReason 失败原因（成功时为 {@code null}）
 */
public record PaymentResult(boolean succeeded, String failureReason) {

    /**
     * 成功。
     *
     * @return 结果
     */
    public static PaymentResult ok() {
        return new PaymentResult(true, null);
    }

    /**
     * 失败。
     *
     * @param reason 原因
     * @return 结果
     */
    public static PaymentResult failed(String reason) {
        return new PaymentResult(false, reason == null || reason.isBlank() ? "渠道未给出原因" : reason);
    }
}
