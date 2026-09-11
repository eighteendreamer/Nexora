package com.nexora.tenant.application.command;

/**
 * 写入租户功能开关命令。
 *
 * @param featureKey 开关标识
 * @param enabled    是否启用
 * @param config     附加配置，可为空
 */
public record PutTenantFeatureCommand(String featureKey, boolean enabled, String config) {
}
