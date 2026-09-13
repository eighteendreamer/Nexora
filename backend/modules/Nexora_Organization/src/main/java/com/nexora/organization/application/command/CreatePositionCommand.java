package com.nexora.organization.application.command;

/**
 * 创建岗位命令。
 *
 * @param code        岗位编码，企业内唯一
 * @param name        岗位名称
 * @param level       职级，可为 {@code null}
 * @param description 描述，可为 {@code null}
 */
public record CreatePositionCommand(String code, String name, Integer level, String description) {
}
