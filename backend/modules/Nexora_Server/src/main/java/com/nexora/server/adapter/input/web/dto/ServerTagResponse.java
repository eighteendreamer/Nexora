package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.query.ServerTagView;
import java.time.Instant;

/**
 * 标签响应（{@code 04-api-contract.md} §1.3）。
 *
 * @param id          标识
 * @param name        名称
 * @param color       颜色，可为 {@code null}
 * @param sortOrder   排序值
 * @param serverCount 使用它的服务器数
 * @param createdAt   创建时间
 */
public record ServerTagResponse(
        long id,
        String name,
        String color,
        int sortOrder,
        long serverCount,
        Instant createdAt) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerTagResponse from(ServerTagView view) {
        return new ServerTagResponse(
                view.id(), view.name(), view.color(), view.sortOrder(),
                view.serverCount(), view.createdAt());
    }
}
