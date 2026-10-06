package com.nexora.server.application.command;

/**
 * 新建服务器分组的命令（对应 {@code POST /api/v1/server-groups}）。
 *
 * @param name        名称（租户内唯一）
 * @param description 描述，可为 {@code null}
 * @param sortOrder   排序值，可为 {@code null}（默认 0）
 */
public record CreateServerGroupCommand(
        String name,
        String description,
        Integer sortOrder) {
}
