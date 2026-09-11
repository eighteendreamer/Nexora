package com.nexora.tenant.application.command;

/**
 * 写入租户配置命令。
 *
 * @param key       配置键
 * @param value     配置值
 * @param valueType 值类型
 */
public record PutTenantSettingCommand(String key, String value, String valueType) {
}
