package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.ConnectionTestView;

/**
 * 连接测试响应（{@code POST /api/v1/servers/{serverId}/connection-test}）。
 *
 * @param success          是否连通
 * @param reason           失败分类，成功时为 {@code null}
 * @param observedHostKey  观察到的指纹，失败时为 {@code null}
 * @param hostKeyAlgorithm 观察到的算法，失败时为 {@code null}
 * @param elapsedMs        耗时（毫秒）
 * @param firstSeen        是否首次记录指纹（TOFU 的「首次接受」）
 * @param hostKeyChanged   是否因<strong>指纹变更</strong>被拒（**安全事件**）
 * @param version          服务器的最新乐观锁版本
 */
public record ConnectionTestResponse(
        boolean success,
        String reason,
        String observedHostKey,
        String hostKeyAlgorithm,
        long elapsedMs,
        boolean firstSeen,
        boolean hostKeyChanged,
        long version) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ConnectionTestResponse from(ConnectionTestView view) {
        return new ConnectionTestResponse(
                view.success(), view.reason(), view.observedHostKey(), view.hostKeyAlgorithm(),
                view.elapsedMs(), view.firstSeen(), view.hostKeyChanged(), view.version());
    }
}
