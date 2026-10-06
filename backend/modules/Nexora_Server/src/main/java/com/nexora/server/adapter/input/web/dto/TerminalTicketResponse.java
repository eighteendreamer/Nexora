package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.TerminalTicketView;
import java.time.Instant;

/**
 * 终端票据响应（{@code POST /api/v1/servers/{serverId}/terminal-ticket}）。
 *
 * <p>拿到它之后，用 {@code WS /ws/servers/{serverId}/terminal?ticket=...} 建立会话。
 *
 * @param ticket    票据值
 * @param expiresAt 过期时间（**60 秒**，一次性）
 */
public record TerminalTicketResponse(String ticket, Instant expiresAt) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TerminalTicketResponse from(TerminalTicketView view) {
        return new TerminalTicketResponse(view.ticket(), view.expiresAt());
    }
}
