package com.nexora.tenant.adapter.input.web.dto;

import com.nexora.tenant.domain.model.Tenant;
import java.time.Instant;

/**
 * 租户详情响应，在租户基本信息之外附带统计。
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TenantDetailResponse(
        Long id,
        String code,
        String name,
        String status,
        Instant expiredAt,
        boolean expired,
        Instant createdAt,
        Instant updatedAt,
        long memberCount,
        long ownerCount,
        long settingCount,
        long enabledFeatureCount,
        String contactName,
        String contactEmail,
        String contactPhone,
        String industry,
        String remark) {

    /** 由领域对象与统计数转换。 */
    public static TenantDetailResponse from(
            Tenant tenant,
            long memberCount,
            long ownerCount,
            long settingCount,
            long enabledFeatureCount) {
        return new TenantDetailResponse(
                tenant.getId(),
                tenant.getCode().value(),
                tenant.getName().value(),
                tenant.getStatus().name(),
                tenant.getExpiredAt(),
                tenant.isExpired(),
                tenant.getCreatedAt(),
                tenant.getUpdatedAt(),
                memberCount,
                ownerCount,
                settingCount,
                enabledFeatureCount,
                tenant.getContactName(),
                tenant.getContactEmail(),
                tenant.getContactPhone(),
                tenant.getIndustry(),
                tenant.getRemark());
    }
}
