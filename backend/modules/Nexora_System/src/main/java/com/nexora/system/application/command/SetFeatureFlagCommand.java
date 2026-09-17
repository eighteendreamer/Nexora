package com.nexora.system.application.command;

/**
 * 设置功能开关命令。
 *
 * <p>租户标识由服务方法显式传入，理由同 {@link SetSystemConfigCommand}。
 *
 * @param code        开关编码
 * @param enabled     目标状态
 * @param description 说明，{@code null} 表示不写说明
 */
public record SetFeatureFlagCommand(String code, boolean enabled, String description) {
}
