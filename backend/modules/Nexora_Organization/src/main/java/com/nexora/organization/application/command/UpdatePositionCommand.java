package com.nexora.organization.application.command;

/**
 * 修改岗位命令。编码不可修改，故不在此列。
 *
 * @param name        新名称，可为 {@code null} 表示不修改
 * @param level       新职级，可为 {@code null} 表示不修改
 * @param description 新描述，可为 {@code null} 表示不修改
 */
public record UpdatePositionCommand(String name, Integer level, String description) {
}
