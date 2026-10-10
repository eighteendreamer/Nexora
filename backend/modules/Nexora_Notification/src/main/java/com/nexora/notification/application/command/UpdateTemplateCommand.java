package com.nexora.notification.application.command;

/**
 * 更新模板的命令（{@code 04-api-contract} 端点 9）。
 *
 * <p>⚠️ <strong>不含模板码</strong> —— 它是被引用的一端，改了会让已配置的工作流
 * 指向不存在的模板（而那个错误<strong>只在发送时</strong>才暴露）。
 *
 * @param title   新标题
 * @param body    新正文
 * @param enabled ⚠️ 是否启用；{@code null} = **不改**（PATCH 语义）。
 *                它承载 {@code 04} §六 第 4 条的「用 {@code enabled = false} 停用」——
 *                本模块**不提供** {@code DELETE}（删除会让历史通知的 {@code template_code} 悬空）
 * @param version 客户端持有的版本（乐观锁；⚠️ {@code null} → 400，不是 409）
 */
public record UpdateTemplateCommand(String title, String body, Boolean enabled, Long version) {
}
