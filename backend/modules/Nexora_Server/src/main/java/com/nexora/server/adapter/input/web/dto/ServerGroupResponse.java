package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.application.query.ServerGroupView;
import java.time.Instant;

/**
 * 分组响应（{@code 04-api-contract.md} §1.3）。
 *
 * @param id          标识
 * @param name        名称
 * @param description 描述，可为 {@code null}
 * @param sortOrder   排序值
 * @param serverCount 组内服务器数
 * @param version     乐观锁版本
 * @param updatedAt   更新时间
 */
public record ServerGroupResponse(
        long id,
        String name,
        String description,
        int sortOrder,
        long serverCount,
        long version,
        Instant updatedAt) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerGroupResponse from(ServerGroupView view) {
        return new ServerGroupResponse(
                view.id(), view.name(), view.description(), view.sortOrder(),
                view.serverCount(), view.version(), view.updatedAt());
    }
}
