package com.nexora.project.application.command;

import java.time.LocalDate;
import java.util.Map;

/**
 * 创建项目命令。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1。<strong>不含 {@code tenantId}</strong>：
 * 租户一律来自 {@code TenantContext}，任何接口都不接受客户端指定租户
 * （§1.2，沿用 M04 决策 D30 与 M05 决策 D51）。
 *
 * @param organizationId 归属企业标识（必填，且必须在当前用户的企业可见范围内）
 * @param code           项目编码（服务端归一为大写）
 * @param name           项目名称
 * @param description    描述，可为 {@code null}
 * @param leadEmployeeId 负责人员工标识，可为 {@code null}
 * @param startDate      计划开始日期，可为 {@code null}
 * @param targetDate     计划完成日期，可为 {@code null}
 * @param customFields   字段标识 → 取值，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateProjectCommand(
        Long organizationId,
        String code,
        String name,
        String description,
        Long leadEmployeeId,
        LocalDate startDate,
        LocalDate targetDate,
        Map<Long, String> customFields,
        String projectType,
        String healthStatus,
        String repoUrl) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateProjectCommand(
            Long organizationId,
            String code,
            String name,
            String description,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            Map<Long, String> customFields) {
        this(organizationId, code, name, description, leadEmployeeId, startDate, targetDate,
                customFields, null, null, null);
    }
}
