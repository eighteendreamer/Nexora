package com.nexora.database.domain.model;

/**
 * 测试连接的**结论信封**（{@code 04} §3.5 —— ⚠️ 恒 200，失败**不是错误码**：
 * 测试正是为了知道「连不连得上」——照 M13 {@code collect} 的判据）。
 *
 * <p>⚠️ {@code accountReadOnly} 的探测是**只读的**（{@code 01} D106）——
 * 不做写探测（探测本身是写操作）；探不出 = {@code null}，**不猜**。
 *
 * @param ok               是否连通
 * @param conclusion       结论分类
 * @param message          可读说明（失败时给「然后做什么」的线索；**不含凭据**）
 * @param serverVersion    目标库版本（连通时有；否则 null）
 * @param accountReadOnly  账号是否只读（true/false；探不出为 null）
 * @param elapsedMillis    耗时毫秒
 */
public record ConnectionProbeResult(
        boolean ok,
        Conclusion conclusion,
        String message,
        String serverVersion,
        Boolean accountReadOnly,
        long elapsedMillis) {

    /** 结论分类（{@code 04} §3.5 的六类——**恰好六个**，{@code 09} 有守卫）。 */
    public enum Conclusion {

        /** 连通。 */
        CONNECTED,

        /** 网络不通 / 端口拒绝。 */
        HOST_UNREACHABLE,

        /** 认证失败（目标库拒绝凭据）。 */
        AUTH_FAILED,

        /** 库不存在（连接串里的库名错了）。 */
        DATABASE_NOT_FOUND,

        /** TLS / SSL 档位与服务器不匹配。 */
        TLS_FAILED,

        /** 连接超时。 */
        TIMEOUT
    }
}
