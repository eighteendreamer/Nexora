package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.application.query.OrganizationDetail;
import java.time.Instant;

/**
 * 企业详情响应。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：详情附带四项统计，
 * 使前端一次拿到概览而不必发四个请求。
 *
 * @param id                  企业标识
 * @param code                企业编码
 * @param name                企业名称
 * @param shortName           简称，可为空
 * @param logoUrl             Logo 地址，可为空
 * @param industry            行业，可为空
 * @param scale               规模，可为空
 * @param status              企业状态
 * @param createdAt           创建时间
 * @param updatedAt           更新时间
 * @param departmentCount     部门总数
 * @param teamCount           团队总数
 * @param positionCount       岗位总数
 * @param activeEmployeeCount 在职员工数
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record OrganizationDetailResponse(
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
        Instant updatedAt,
        long departmentCount,
        long teamCount,
        long positionCount,
        long activeEmployeeCount) {

    /**
     * 由读模型转换。
     *
     * @param detail 企业详情读模型
     * @return 响应 DTO
     */
    public static OrganizationDetailResponse from(OrganizationDetail detail) {
        return new OrganizationDetailResponse(
                detail.id(),
                detail.code(),
                detail.name(),
                detail.shortName(),
                detail.logoUrl(),
                detail.industry(),
                detail.scale(),
                detail.legalName(),
                detail.creditCode(),
                detail.website(),
                detail.address(),
                detail.contactName(),
                detail.status(),
                detail.createdAt(),
                detail.updatedAt(),
                detail.departmentCount(),
                detail.teamCount(),
                detail.positionCount(),
                detail.activeEmployeeCount());
    }
}
