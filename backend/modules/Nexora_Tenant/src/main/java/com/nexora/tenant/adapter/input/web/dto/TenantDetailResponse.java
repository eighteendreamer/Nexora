package com.nexora.tenant.adapter.input.web.dto;

import java.time.Instant;

/**
 * 租户详情响应，在租户基本信息之外附带统计。
 *
 * @param id                  租户标识
 * @param code                租户编码
 * @param name                租户名称
 * @param status              租户状态
 * @param expiredAt           到期时间
 * @param expired             是否已过期
 * @param createdAt           创建时间
 * @param updatedAt           更新时间
 * @param memberCount         生效中的成员数
 * @param ownerCount          生效中的所有者数
 * @param settingCount        租户覆盖的配置项数
 * @param enabledFeatureCount 已启用的开关数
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
        long enabledFeatureCount) {
}
