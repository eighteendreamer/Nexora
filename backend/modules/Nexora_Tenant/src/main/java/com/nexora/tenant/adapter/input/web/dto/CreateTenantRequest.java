package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * 创建租户请求。
 *
 * @param code        租户编码，创建后不可修改
 * @param name        租户名称
 * @param ownerUserId 所有者用户标识
 * @param expiredAt   到期时间，可为空表示不过期
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateTenantRequest(
        @NotBlank(message = "租户编码不能为空")
                @Pattern(regexp = "^[a-z][a-z0-9-]{2,31}$", message = "租户编码格式不合法")
                String code,
        @NotBlank(message = "租户名称不能为空") @Size(max = 64, message = "租户名称不能超过 64 个字符")
                String name,
        @NotBlank(message = "所有者不能为空") String ownerUserId,
        Instant expiredAt,
        @Size(max = 64, message = "联系人不能超过 64 个字符") String contactName,
        @Size(max = 128, message = "联系邮箱不能超过 128 个字符") String contactEmail,
        @Size(max = 32, message = "联系电话不能超过 32 个字符") String contactPhone,
        @Size(max = 64, message = "所属行业不能超过 64 个字符") String industry,
        @Size(max = 500, message = "备注不能超过 500 个字符") String remark) {

    /** 兼容旧 4 参构造。 */
    public CreateTenantRequest(String code, String name, String ownerUserId, Instant expiredAt) {
        this(code, name, ownerUserId, expiredAt, null, null, null, null, null);
    }
}
