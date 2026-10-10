package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 更新模板请求（{@code 04-api-contract} 端点 9）。
 *
 * <p>⚠️ <strong>不含模板码</strong> —— 它是被引用的一端（{@code 04} §2.3）。
 *
 * @param title   新标题
 * @param body    新正文
 * @param version 客户端持有的版本（⚠️ 必填 —— 缺它是 400，不是 409）
 */
public record UpdateTemplateRequest(
        @NotBlank(message = "标题不能为空") String title,
        @NotBlank(message = "正文不能为空") String body,
        /** ⚠️ 是否启用；{@code null} = **不改**（`04` §六 第 4 条：用停用代替删除）。 */
        Boolean enabled,
        @NotNull(message = "缺少 version 参数") Long version) {
}
