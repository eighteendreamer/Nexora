package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建标签的请求体（{@code POST /api/v1/server-tags}）。
 *
 * @param name      名称（租户内唯一）
 * @param color     颜色（{@code #RGB} / {@code #RRGGBB}），可为 {@code null}
 * @param sortOrder 排序值，可为 {@code null}
 */
public record CreateServerTagRequest(
        @NotBlank(message = "标签名称不能为空")
        @Size(max = 64, message = "标签名称不能超过 64 个字符")
        String name,
        @Size(max = 16, message = "颜色格式不合法")
        String color,
        Integer sortOrder) {
}
