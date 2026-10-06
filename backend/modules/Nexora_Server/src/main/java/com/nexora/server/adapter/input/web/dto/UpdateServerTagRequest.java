package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.Size;

/**
 * 更新标签的请求体（{@code PATCH /api/v1/server-tags/{id}}）。
 *
 * <p>⚠️ <strong>没有 {@code version}</strong> —— 标签表没有 {@code version} 列
 * （它是简单配置实体，并发改名的后果是「后写的生效」，不会数据损坏）。
 *
 * <p>⚠️ {@code color} 的 {@code null} 表示「不改」、<strong>空串表示「清空」</strong> ——
 * 与 {@code description} 用 {@code clearXxx} 标志不同：
 * 「标签没有颜色」是<strong>合法的业务状态</strong>，而界面上的「选色」与「清除」
 * 本来就是两个动作。
 *
 * @param name      新名称，{@code null} 表示不改
 * @param color     新颜色，{@code null} 表示不改，空串表示清空
 * @param sortOrder 新排序值，{@code null} 表示不改
 */
public record UpdateServerTagRequest(
        @Size(max = 64, message = "标签名称不能超过 64 个字符")
        String name,
        @Size(max = 16, message = "颜色格式不合法")
        String color,
        Integer sortOrder) {
}
