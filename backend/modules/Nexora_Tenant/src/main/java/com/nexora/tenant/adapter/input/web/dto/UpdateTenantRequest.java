package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * 修改租户请求。编码不可修改，故不在此列。
 *
 * @param name      新名称，为空表示不修改
 * @param expiredAt 新到期时间，为空表示不修改
 */
public record UpdateTenantRequest(
        @Size(max = 64, message = "租户名称不能超过 64 个字符") String name, Instant expiredAt) {
}
