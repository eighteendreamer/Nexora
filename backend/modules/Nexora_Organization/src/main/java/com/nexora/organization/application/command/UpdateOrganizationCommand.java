package com.nexora.organization.application.command;

/**
 * 修改企业命令。编码不可修改，故不在此列。
 *
 * <p>字段为 {@code null} 表示不修改该字段。
 *
 * @param name      新名称，可为 {@code null}
 * @param shortName 新简称，可为 {@code null}
 * @param logoUrl   新 Logo 地址，可为 {@code null}
 * @param industry    新行业，可为 {@code null}
 * @param scale       新规模，可为 {@code null}
 * @param legalName   法定全称，可为 {@code null}
 * @param creditCode  统一社会信用代码，可为 {@code null}
 * @param website     官网，可为 {@code null}
 * @param address     办公地址，可为 {@code null}
 * @param contactName 联系人，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateOrganizationCommand(
        String name,
        String shortName,
        String logoUrl,
        String industry,
        String scale,
        String legalName,
        String creditCode,
        String website,
        String address,
        String contactName) {

    /** 兼容旧构造器。 */
    public UpdateOrganizationCommand(
            String name, String shortName, String logoUrl, String industry, String scale) {
        this(name, shortName, logoUrl, industry, scale, null, null, null, null, null);
    }
}
