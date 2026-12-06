package com.nexora.organization.application.query;

import com.nexora.organization.domain.model.Organization;
import java.time.Instant;

/**
 * 企业详情读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：详情响应需附带部门数、团队数、
 * 岗位数、在职员工数四项统计。刻意做成读模型而不是把统计值塞进企业聚合——
 * 统计需要跨聚合查询，写进聚合会让领域对象依赖仓储。
 *
 * @param id                  企业标识
 * @param code                企业编码
 * @param name                企业名称
 * @param shortName           简称，可为 {@code null}
 * @param logoUrl             Logo 地址，可为 {@code null}
 * @param industry            行业，可为 {@code null}
 * @param scale               规模，可为 {@code null}
 * @param status              企业状态
 * @param createdAt           创建时间
 * @param updatedAt           更新时间
 * @param departmentCount     部门总数
 * @param teamCount           团队总数
 * @param positionCount       岗位总数
 * @param activeEmployeeCount 在职员工数
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record OrganizationDetail(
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
     * 由聚合与统计值组装。
     *
     * @param organization        企业聚合
     * @param departmentCount     部门总数
     * @param teamCount           团队总数
     * @param positionCount       岗位总数
     * @param activeEmployeeCount 在职员工数
     * @return 详情读模型
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static OrganizationDetail of(
            Organization organization,
            long departmentCount,
            long teamCount,
            long positionCount,
            long activeEmployeeCount) {
        return new OrganizationDetail(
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
                organization.getUpdatedAt(),
                departmentCount,
                teamCount,
                positionCount,
                activeEmployeeCount);
    }
}
