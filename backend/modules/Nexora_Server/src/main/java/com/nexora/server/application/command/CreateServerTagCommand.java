package com.nexora.server.application.command;

/**
 * 新建服务器标签的命令（对应 {@code POST /api/v1/server-tags}）。
 *
 * @param name      名称（租户内唯一）
 * @param color     颜色（{@code #RGB} 或 {@code #RRGGBB}），可为 {@code null}
 * @param sortOrder 排序值，可为 {@code null}（默认 0）
 */
public record CreateServerTagCommand(
        String name,
        String color,
        Integer sortOrder) {
}
