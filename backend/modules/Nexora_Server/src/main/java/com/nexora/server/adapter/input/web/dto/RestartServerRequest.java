package com.nexora.server.adapter.input.web.dto;

/**
 * 重启服务器的请求体（{@code POST /api/v1/servers/{serverId}/restart}）。
 *
 * @param confirmed 必须为 {@code true}，否则 428
 * @param graceful  {@code true}（或缺失）= {@code systemctl reboot}；
 *                  {@code false} = {@code reboot -f}
 */
public record RestartServerRequest(Boolean confirmed, Boolean graceful) {
}
