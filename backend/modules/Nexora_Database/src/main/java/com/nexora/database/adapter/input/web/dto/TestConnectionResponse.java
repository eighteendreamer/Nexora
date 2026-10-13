package com.nexora.database.adapter.input.web.dto;

import com.nexora.database.domain.model.ConnectionProbeResult;

/**
 * 测试连接的**结论信封**（{@code 04} §3.5 —— ⚠️ 恒 200）。
 *
 * <p>失败不是错误码：{@code ok=false} + 分类 {@code kind} + 可读 {@code message}
 * （给「然后做什么」的线索）。{@code accountReadOnly} 探不出时为 {@code null}（**不猜**）。
 *
 * @param ok              是否连通
 * @param kind            结论分类（CONNECTED / HOST_UNREACHABLE / AUTH_FAILED /
 *                        DATABASE_NOT_FOUND / TLS_FAILED / TIMEOUT）
 * @param message         可读说明（**不含凭据**）
 * @param serverVersion   目标库版本（连通时有）
 * @param accountReadOnly 账号是否只读（true/false；探不出为 null）
 * @param elapsedMillis   耗时毫秒
 */
public record TestConnectionResponse(
        boolean ok,
        String kind,
        String message,
        String serverVersion,
        Boolean accountReadOnly,
        long elapsedMillis) {

    /**
     * 由探测结果装配。
     *
     * @param result 探测结果
     * @return 响应
     */
    public static TestConnectionResponse from(ConnectionProbeResult result) {
        return new TestConnectionResponse(
                result.ok(),
                result.conclusion().name(),
                result.message(),
                result.serverVersion(),
                result.accountReadOnly(),
                result.elapsedMillis());
    }
}
