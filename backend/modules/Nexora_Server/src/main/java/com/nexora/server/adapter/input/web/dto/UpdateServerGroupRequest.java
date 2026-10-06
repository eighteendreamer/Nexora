package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 更新分组的请求体（{@code PATCH /api/v1/server-groups/{id}}）。
 *
 * <p>⚠️ {@code version} 的 {@code @NotNull} 理由见
 * {@link UpdateServerRequest}（命令里是原始类型 {@code long}，
 * 缺字段会被静默填成 0 并误报 409）。
 *
 * @param version          乐观锁版本（**必填**）
 * @param name             新名称，{@code null} 表示不改
 * @param description      新描述，{@code null} 表示不改
 * @param clearDescription 是否清空描述
 * @param sortOrder        新排序值，{@code null} 表示不改
 */
public record UpdateServerGroupRequest(
        @NotNull(message = "缺少版本号（乐观锁需要它）")
        Long version,
        @Size(max = 64, message = "分组名称不能超过 64 个字符")
        String name,
        @Size(max = 500, message = "分组描述不能超过 500 个字符")
        String description,
        Boolean clearDescription,
        Integer sortOrder) {
}
