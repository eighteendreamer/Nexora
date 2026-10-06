package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.domain.repository.ServerPortRepository;

/**
 * 监听端口响应（{@code 04-api-contract.md} §2.3）。
 *
 * @param port        端口号
 * @param protocol    协议（{@code tcp} / {@code udp}）
 * @param bindAddress 绑定地址，可为 {@code null}
 * @param processName 进程名，可为 {@code null}
 */
public record ServerPortResponse(
        int port,
        String protocol,
        String bindAddress,
        String processName) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerPortResponse from(ServerPortRepository.PortView view) {
        return new ServerPortResponse(
                view.port(), view.protocol(), view.bindAddress(), view.processName());
    }
}
