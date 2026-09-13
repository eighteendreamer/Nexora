package com.nexora.organization.application.command;

/**
 * 创建团队命令。
 *
 * @param code        团队编码，企业内唯一
 * @param name        团队名称
 * @param description 描述，可为 {@code null}
 */
public record CreateTeamCommand(String code, String name, String description) {
}
