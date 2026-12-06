package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.domain.model.Organization;
import java.time.Instant;

/**
 * 企业响应。
 *
 * @param id        企业标识
 * @param code      企业编码
 * @param name      企业名称
 * @param shortName 简称，可为空
 * @param logoUrl   Logo 地址，可为空
 * @param industry  行业，可为空
 * @param scale     规模，可为空
 * @param status    企业状态
 * @param createdAt 创建时间
 * @param updatedAt 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record OrganizationResponse(
        Long id,
        String code,
        String name,
        String shortName,
        String logoUrl,
        String industry,
        String scale,
        String legalName,
        String creditCode,
        String website,
        String address,
        String contactName,
        String status,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由领域对象转换。
     *
     * @param organization 企业聚合
     * @return 响应 DTO
     */
    public static OrganizationResponse from(Organization organization) {
        return new OrganizationResponse(
                organization.getId(),
                organization.getCode().value(),
                organization.getName().value(),
                organization.getShortName() == null
                        ? null
                        : organization.getShortName().value(),
                organization.getLogoUrl(),
                organization.getIndustry(),
                organization.getScale(),
                organization.getLegalName(),
                organization.getCreditCode(),
                organization.getWebsite(),
                organization.getAddress(),
                organization.getContactName(),
                organization.getStatus().name(),
                organization.getCreatedAt(),
                organization.getUpdatedAt());
    }
}
