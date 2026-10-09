package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 新建模板请求（{@code 04-api-contract} 端点 8）。
 *
 * @param code  模板码（形如 {@code task.assigned}）
 * @param title 标题（可含占位符）
 * @param body  正文（可含占位符）
 */
public record CreateTemplateRequest(
        @NotBlank(message = "模板码不能为空") String code,
        @NotBlank(message = "标题不能为空") String title,
        @NotBlank(message = "正文不能为空") String body) {
}
