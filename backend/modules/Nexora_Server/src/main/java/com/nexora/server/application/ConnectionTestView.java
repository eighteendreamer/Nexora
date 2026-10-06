package com.nexora.server.application;

/**
 * 一次连接测试的结果（{@code 04-api-contract.md} §1.1 端点 6）。
 *
 * <h2>⚠️ 失败时给的是「分类」而不是原始报错</h2>
 * <p>{@code 00-scope.md} D9 的审计清单与 §2.6 的响应说明都要求如此 ——
 * 原始报错可能含 IP、端口、甚至认证细节。
 *
 * <h2>⚠️ {@code hostKeyChanged} 与 {@code success} 是两个独立的维度</h2>
 * <p>指纹变更时：{@code success = false}、{@code hostKeyChanged = true}。
 * 它们不能合并成一个布尔 ——
 * 「连不上」与「连上了但对方换了密钥」对用户是<strong>完全不同</strong>的两件事，
 * 后者是<strong>安全事件</strong>。
 *
 * @param success          是否连通
 * @param reason           失败分类（{@code ConnectionProbeResult.FailureReason} 的名字），成功时为 {@code null}
 * @param observedHostKey  观察到的指纹（43 字符 Base64），失败时为 {@code null}
 * @param hostKeyAlgorithm 观察到的算法（如 {@code ssh-ed25519}），失败时为 {@code null}
 * @param elapsedMs        耗时（毫秒）
 * @param firstSeen        是否是<strong>首次</strong>记录到指纹（TOFU 的「首次接受」）
 * @param hostKeyChanged   是否因<strong>指纹变更</strong>被拒（安全事件）
 * @param version          服务器的最新乐观锁版本（前端据此刷新）
 */
public record ConnectionTestView(
        boolean success,
        String reason,
        String observedHostKey,
        String hostKeyAlgorithm,
        long elapsedMs,
        boolean firstSeen,
        boolean hostKeyChanged,
        long version) {
}
