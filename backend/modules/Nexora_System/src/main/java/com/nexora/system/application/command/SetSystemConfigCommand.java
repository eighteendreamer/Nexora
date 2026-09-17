package com.nexora.system.application.command;

/**
 * 设置系统参数命令。
 *
 * <p>租户标识刻意<strong>不放在命令里</strong>，而是由调用方显式传给服务方法：
 * 写接口只接受上下文或路径参数里的租户，不接受请求体自报租户
 * （{@code 04-api-contract.md} §1.2），放在命令对象里迟早会有人从请求体透传。
 *
 * @param key         配置键
 * @param value       值（敏感项只接受 {@code vault://} 引用）
 * @param valueType   值类型：STRING / NUMBER / BOOLEAN / JSON；已存在的配置键会沿用其
 *                    已声明的类型，此处只做一致性校验
 * @param description 说明，{@code null} 表示不写说明
 */
public record SetSystemConfigCommand(
        String key, String value, String valueType, String description) {
}
