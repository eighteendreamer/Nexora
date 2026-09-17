package com.nexora.system.application.command;

/**
 * 停用模块命令（高危，需二次确认）。
 *
 * @param reason    停用原因，会写入审计明细；{@code null} 时记为「未填写」
 * @param confirmed 是否已二次确认
 */
public record DisableModuleCommand(String reason, boolean confirmed) {
}
