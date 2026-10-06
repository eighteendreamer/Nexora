package com.nexora.server.application.query;

import java.time.Instant;

/**
 * 服务器分组读模型（{@code 04-api-contract.md} §1.3）。
 *
 * @param id          标识
 * @param name        名称
 * @param description 描述，可为 {@code null}
 * @param sortOrder   排序值
 * @param serverCount 组内服务器数
 * @param version     乐观锁版本
 * @param updatedAt   更新时间
 */
public record ServerGroupView(
        long id,
        String name,
        String description,
        int sortOrder,
        long serverCount,
        long version,
        Instant updatedAt) {
}
