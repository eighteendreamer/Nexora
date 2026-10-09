package com.nexora.notification.application.command;

import com.nexora.notification.domain.model.TemplateCode;

/**
 * 新建模板的命令（{@code 04-api-contract} 端点 8）。
 *
 * @param code  模板码
 * @param title 标题（可含占位符）
 * @param body  正文（可含占位符）
 */
public record CreateTemplateCommand(TemplateCode code, String title, String body) {
}
