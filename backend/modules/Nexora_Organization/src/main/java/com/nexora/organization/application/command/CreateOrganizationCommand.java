package com.nexora.organization.application.command;

/**
 * 创建企业命令。
 *
 * <p>编码创建后不可修改，因此只出现在创建命令中。
 *
 * @param code      企业编码，租户内唯一
 * @param name      企业名称
 * @param shortName 简称，可为 {@code null}
 * @param industry  行业，可为 {@code null}
 * @param scale     规模，可为 {@code null}
 */
public record CreateOrganizationCommand(
        String code, String name, String shortName, String industry, String scale) {
}
