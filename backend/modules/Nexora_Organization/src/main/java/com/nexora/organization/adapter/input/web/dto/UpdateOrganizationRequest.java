package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 修改企业请求。
 *
 * <p>编码刻意不在字段列表里：编码是对外引用键，允许修改会让已引用它的
 * 外部系统静默失联（{@code 04-api-contract.md} §2.4）。
 *
 * <p>为 {@code null} 的字段视为「未提供」而保持原值（PATCH 语义）。
 *
 * @param name      企业名称，可为空表示不修改
 * @param shortName 简称，可为空表示不修改
 * @param logoUrl   Logo 地址，可为空表示不修改
 * @param industry  行业，可为空表示不修改
 * @param scale     规模，可为空表示不修改
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateOrganizationRequest(
        @Size(max = 64, message = "企业名称不能超过 64 个字符") String name,
        @Size(max = 64, message = "企业简称不能超过 64 个字符") String shortName,
        @Size(max = 512, message = "Logo 地址不能超过 512 个字符")
                @Pattern(regexp = "^$|^(https?)://.+$", message = "Logo 地址必须是 http(s) 链接")
                String logoUrl,
        @Size(max = 64, message = "行业不能超过 64 个字符") String industry,
        @Size(max = 32, message = "规模不能超过 32 个字符") String scale,
        @Size(max = 128, message = "法定全称不能超过 128 个字符") String legalName,
        @Size(max = 64, message = "统一社会信用代码不能超过 64 个字符") String creditCode,
        @Size(max = 256, message = "官网不能超过 256 个字符") String website,
        @Size(max = 256, message = "地址不能超过 256 个字符") String address,
        @Size(max = 64, message = "联系人不能超过 64 个字符") String contactName) {

    /** 兼容旧构造器。 */
    public UpdateOrganizationRequest(
            String name, String shortName, String logoUrl, String industry, String scale) {
        this(name, shortName, logoUrl, industry, scale, null, null, null, null, null);
    }
}
