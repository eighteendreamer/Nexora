package com.nexora.system.application.command;

/**
 * 删除自定义字段定义命令（高危，需二次确认）。
 *
 * <p>删除定义会<strong>连带删除该字段的所有取值</strong>（外键 CASCADE）。
 * 影响行数由服务先查 {@code countValues} 再写入审计，管理员据此决定是否继续
 * （{@code 04-api-contract.md} §7、决策 D26）——没有这一步，他就是在不知情的情况下丢数据。
 *
 * @param confirmed 是否已二次确认
 */
public record DeleteCustomFieldDefinitionCommand(boolean confirmed) {
}
