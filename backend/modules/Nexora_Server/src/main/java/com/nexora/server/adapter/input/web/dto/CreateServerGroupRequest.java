package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建分组的请求体（{@code POST /api/v1/server-groups}）。
 *
 * @param name        名称（租户内唯一）
 * @param description 描述，可为 {@code null}
 * @param sortOrder   排序值，可为 {@code null}
 */
public record CreateServerGroupRequest(
        @NotBlank(message = "分组名称不能为空")
        @Size(max = 64, message = "分组名称不能超过 64 个字符")
        String name,
        @Size(max = 500, message = "分组描述不能超过 500 个字符")
        String description,
        Integer sortOrder) {
}
