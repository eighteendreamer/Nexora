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
public record CreateTenantRequest(
        @NotBlank(message = "租户编码不能为空")
                @Pattern(regexp = "^[a-z][a-z0-9-]{2,31}$", message = "租户编码格式不合法")
                String code,
        @NotBlank(message = "租户名称不能为空") @Size(max = 64, message = "租户名称不能超过 64 个字符")
                String name,
        @NotBlank(message = "所有者不能为空") String ownerUserId,
        Instant expiredAt) {
}
