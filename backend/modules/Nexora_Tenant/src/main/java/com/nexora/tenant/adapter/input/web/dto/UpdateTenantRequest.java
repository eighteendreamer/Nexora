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
        @Size(max = 64, message = "租户名称不能超过 64 个字符") String name,
        Instant expiredAt,
        Boolean clearExpiredAt,
        @Size(max = 64, message = "联系人不能超过 64 个字符") String contactName,
        @Size(max = 128, message = "联系邮箱不能超过 128 个字符") String contactEmail,
        @Size(max = 32, message = "联系电话不能超过 32 个字符") String contactPhone,
        @Size(max = 64, message = "所属行业不能超过 64 个字符") String industry,
        @Size(max = 500, message = "备注不能超过 500 个字符") String remark) {

    /** 兼容旧 2 参构造。 */
    public UpdateTenantRequest(String name, Instant expiredAt) {
        this(name, expiredAt, null, null, null, null, null, null);
    }

    /** 兼容旧 7 参构造。 */
    public UpdateTenantRequest(
            String name,
            Instant expiredAt,
            String contactName,
            String contactEmail,
            String contactPhone,
            String industry,
            String remark) {
        this(name, expiredAt, null, contactName, contactEmail, contactPhone, industry, remark);
    }
}
