package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.domain.model.Tenant;
import java.time.Instant;

/**
 * 租户响应。
 *
 * @param id        租户标识
 * @param code      租户编码
 * @param name      租户名称
 * @param status    租户状态
 * @param expiredAt 到期时间，可为空
 * @param expired   是否已过期
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TenantResponse(
        Long id,
        String code,
        String name,
        String status,
        Instant expiredAt,
        boolean expired,
        Instant createdAt,
        Instant updatedAt,
        String contactName,
        String contactEmail,
        String contactPhone,
        String industry,
        String remark) {

    /**
     * 由领域对象转换。
     *
     * @param tenant 租户聚合
     * @return 响应 DTO
     */
    public static TenantResponse from(Tenant tenant) {
        return new TenantResponse(
                tenant.getId(),
                tenant.getCode().value(),
                tenant.getName().value(),
                tenant.getStatus().name(),
                tenant.getExpiredAt(),
                tenant.isExpired(),
                tenant.getCreatedAt(),
                tenant.getUpdatedAt(),
                tenant.getContactName(),
                tenant.getContactEmail(),
                tenant.getContactPhone(),
                tenant.getIndustry(),
                tenant.getRemark());
    }
}
