package com.nexora.requirement.application.command;

import java.time.LocalDate;
import java.util.Map;

/**
 * 创建需求的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。它<strong>不含 {@code tenantId}</strong>：
 * 租户一律来自服务端上下文（{@code TenantContext}），做成可传入的参数会让任何持有
 * {@code requirement:create} 的用户往别的租户写数据，而这类越权不会报错。
 *
 * <p><strong>「请求里显式给的字段优先」</strong>（§3.1）：{@code templateId} 提供默认值时，
 * 命令里<strong>非 {@code null}</strong> 的字段覆盖模板的默认值。
 * 创建没有「上一版取值」可言，因此不需要「未传 vs 传 null」的区分
 * （那是 {@link UpdateRequirementCommand} 才需要的）。
 *
 * @param projectId        项目归属，可为 {@code null}（草稿允许无项目）
 * @param title            标题（必填）
 * @param description      正文，可为 {@code null}
 * @param requirementType  类型，可为 {@code null}（由模板默认值或领域默认值补齐）
 * @param priority         优先级编码，可为 {@code null}
 * @param parentId         父需求，可为 {@code null}
 * @param ownerEmployeeId  负责人员工标识，可为 {@code null}
 * @param dueDate          截止日期，可为 {@code null}
 * @param customFields     字段标识 → 取值，可为 {@code null}
 * @param templateId       模板标识，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateRequirementCommand(
        Long projectId,
        String title,
        String description,
        String requirementType,
        String priority,
        Long parentId,
        Long ownerEmployeeId,
        LocalDate dueDate,
        Map<Long, String> customFields,
        Long templateId,
        String acceptanceCriteria,
        Integer storyPoints) {

    /** 兼容旧 10 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateRequirementCommand(
            Long projectId,
            String title,
            String description,
            String requirementType,
            String priority,
            Long parentId,
            Long ownerEmployeeId,
            LocalDate dueDate,
            Map<Long, String> customFields,
            Long templateId) {
        this(projectId, title, description, requirementType, priority, parentId,
                ownerEmployeeId, dueDate, customFields, templateId, null, null);
    }
}
