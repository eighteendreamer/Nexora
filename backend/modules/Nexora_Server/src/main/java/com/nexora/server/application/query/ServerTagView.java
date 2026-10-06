package com.nexora.server.application.query;

import java.time.Instant;

/**
 * 服务器标签读模型（{@code 04-api-contract.md} §1.3）。
 *
 * @param id          标识
 * @param name        名称
 * @param color       颜色（{@code #RGB} / {@code #RRGGBB}），可为 {@code null}
 * @param sortOrder   排序值
 * @param serverCount 使用它的服务器数（**删除确认文案要用**）
 * @param createdAt   创建时间
 */
public record ServerTagView(
        long id,
        String name,
        String color,
        int sortOrder,
        long serverCount,
        Instant createdAt) {
}
