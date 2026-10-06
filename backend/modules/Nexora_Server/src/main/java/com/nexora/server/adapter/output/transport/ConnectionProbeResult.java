package com.nexora.server.adapter.output.transport;

import java.time.Duration;

/**
 * 一次连接性探测的结果（{@code 04-api-contract.md} §三）。
 *
 * <h2>⚠️ 失败时给<u>分类</u>，不给原始报错</h2>
 * <p>{@code 00-scope.md} D9 的审计清单：审计「不含服务端原始报错」——
 * 原始报错可能含 IP、端口、甚至认证细节。
 * <p>而<strong>分类</strong>足够用户定位问题（「端口没开」vs「密码错了」）。
 *
 * @param success    是否成功
 * @param reason     失败分类，成功时为 {@code null}
 * @param observedHostKey 观察到的主机密钥指纹（43 字符 Base64），失败时为 {@code null}
 * @param hostKeyAlgorithm 主机密钥算法，失败时为 {@code null}
 * @param elapsed    耗时
 */
public record ConnectionProbeResult(
        boolean success,
        FailureReason reason,
        String observedHostKey,
        String hostKeyAlgorithm,
        Duration elapsed) {

    /**
     * 失败分类。
     *
     * <p>⚠️ <strong>这五个值不是「所有可能的失败」</strong>，
     * 而是「用户能据此采取不同动作的失败」——
     * 分得太细会让界面无法给出不同的建议。
     */
    public enum FailureReason {

        /** 连接被拒（端口没开 / 服务没起）。 */
        CONNECTION_REFUSED,

        /** 超时（网络不通 / 防火墙丢包）。 */
        TIMEOUT,

        /** 域名解析失败。 */
        DNS_FAILURE,

        /** 认证失败（用户名 / 凭据不对）。 */
        AUTH_FAILED,

        /** 主机密钥校验失败（变更 / 未知）。 */
        HOST_KEY_REJECTED,

        /** 其他（含未知的 IO 错误）。 */
        OTHER
    }

    /**
     * 构造一个成功结果。
     *
     * @param observedHostKey  观察到的指纹
     * @param hostKeyAlgorithm 算法
     * @param elapsed          耗时
     * @return 结果
     */
    public static ConnectionProbeResult ok(
            String observedHostKey, String hostKeyAlgorithm, Duration elapsed) {
        return new ConnectionProbeResult(true, null, observedHostKey, hostKeyAlgorithm, elapsed);
    }

    /**
     * 构造一个失败结果。
     *
     * @param reason  分类
     * @param elapsed 耗时
     * @return 结果
     */
    public static ConnectionProbeResult fail(FailureReason reason, Duration elapsed) {
        return new ConnectionProbeResult(false, reason, null, null, elapsed);
    }
}
