package com.nexora.server.application.command;

/**
 * 更新服务器标签的命令（对应 {@code PATCH /api/v1/server-tags/{id}}）。
 *
 * @param tagId     标签标识
 * @param name      新名称，{@code null} 表示不改
 * @param color     新颜色，{@code null} 表示不改
 * @param sortOrder 新排序值，{@code null} 表示不改
 */
public record UpdateServerTagCommand(
        long tagId,
        String name,
        String color,
        Integer sortOrder) {
}
