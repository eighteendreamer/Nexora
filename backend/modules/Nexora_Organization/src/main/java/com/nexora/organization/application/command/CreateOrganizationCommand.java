package com.nexora.organization.application.command;

/**
 * 创建企业命令。
 *
 * <p>编码创建后不可修改，因此只出现在创建命令中。
 *
 * @param code      企业编码，租户内唯一
 * @param name      企业名称
 * @param shortName 简称，可为 {@code null}
 * @param industry    行业，可为 {@code null}
 * @param scale       规模，可为 {@code null}
 * @param legalName   法定全称，可为 {@code null}
 * @param creditCode  统一社会信用代码，可为 {@code null}
 * @param website     官网，可为 {@code null}
 * @param address     办公地址，可为 {@code null}
 * @param contactName 联系人，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateOrganizationCommand(
        String code,
        String name,
        String shortName,
        String industry,
        String scale,
        String legalName,
        String creditCode,
        String website,
        String address,
        String contactName) {

    /** 兼容旧构造器。 */
    public CreateOrganizationCommand(
            String code, String name, String shortName, String industry, String scale) {
        this(code, name, shortName, industry, scale, null, null, null, null, null);
    }
}
