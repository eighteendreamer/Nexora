package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建企业请求。
 *
 * @param code      企业编码，租户内唯一且创建后不可修改
 * @param name      企业名称
 * @param shortName 简称，可为空
 * @param industry  行业，可为空
 * @param scale     规模，可为空
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateOrganizationRequest(
        @NotBlank(message = "企业编码不能为空")
                @Pattern(regexp = "^[a-z][a-z0-9-]{1,31}$", message = "企业编码格式不合法")
                String code,
        @NotBlank(message = "企业名称不能为空")
                @Size(max = 64, message = "企业名称不能超过 64 个字符")
                String name,
        @Size(max = 64, message = "企业简称不能超过 64 个字符") String shortName,
        @Size(max = 64, message = "行业不能超过 64 个字符") String industry,
        @Size(max = 32, message = "规模不能超过 32 个字符") String scale,
        @Size(max = 128, message = "法定全称不能超过 128 个字符") String legalName,
        @Size(max = 64, message = "统一社会信用代码不能超过 64 个字符") String creditCode,
        @Size(max = 256, message = "官网不能超过 256 个字符") String website,
        @Size(max = 256, message = "地址不能超过 256 个字符") String address,
        @Size(max = 64, message = "联系人不能超过 64 个字符") String contactName) {

    /** 兼容旧构造器。 */
    public CreateOrganizationRequest(
            String code, String name, String shortName, String industry, String scale) {
        this(code, name, shortName, industry, scale, null, null, null, null, null);
    }
}
