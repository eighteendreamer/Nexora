package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 企业创建事件。
 *
 * <p>企业创建时发布，包括「租户创建时自动建同名企业」这条路径。
 * 订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param code           企业编码
 * @param name           企业名称
 * @param occurredAt     发生时间
 */
public record OrganizationCreatedEvent(
        long tenantId, long organizationId, String code, String name, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param code           企业编码
     * @param name           企业名称
     * @return 企业创建事件
     */
    public static OrganizationCreatedEvent of(
            long tenantId, long organizationId, String code, String name) {
        return new OrganizationCreatedEvent(tenantId, organizationId, code, name, Instant.now());
    }
}
