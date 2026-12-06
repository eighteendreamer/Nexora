package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.CreateRequirementCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Map;

/**
 * 创建需求请求。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。
 *
 * <p><strong>没有 {@code tenantId}</strong>：租户一律取自服务端上下文（契约 §1.2）。
 * 做成可传入的参数会让任何持有 {@code requirement:create} 的用户往别的租户建需求，
 * 而这类越权不会报错，只会静默串数据。
 *
 * <p><strong>{@code customFields} 的键是字段标识的字符串形式</strong>（如 {@code "12"}）：
 * JSON 的对象键只能是字符串，而字段标识在库里是数字。声明成 {@code Map<Long, String>}
 * 会让 Jackson 在部分配置下产生不可预期的键归一。控制器负责转成
 * {@code Map<Long, String>}，并在键不是数字时返回 400。
 *
 * <p><strong>{@code requirementType} / {@code priority} 是字符串而不是枚举</strong>：
 * 声明成枚举会让非法值在反序列化阶段被框架拒绝，错误信息来自框架而不是本模块的
 * 错误码体系。转换只在应用层做一次（{@code RequirementCommandService.requireType}）。
 *
 * @param projectId       归属项目标识，可为 {@code null}（{@code DRAFT} 允许无项目）
 * @param title           标题（1–256，非空白）
 * @param description     正文（≤ 20000），可为 {@code null}
 * @param requirementType 类型（{@code EPIC} / {@code STORY} / {@code SUBTASK}），可为 {@code null}（默认 {@code STORY}）
 * @param priority        优先级编码，可为 {@code null}（提供时必须存在于 M04 的字典）
 * @param parentId        父需求标识，可为 {@code null}
 * @param ownerEmployeeId 负责人员工标识，可为 {@code null}
 * @param dueDate         截止日期，可为 {@code null}（允许早于今天）
 * @param customFields    自定义字段取值（字段标识 → 值），可为 {@code null}
 * @param templateId      模板标识，可为 {@code null}（提供时请求里显式给的字段优先）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateRequirementRequest(
        Long projectId,
        @NotBlank(message = "需求标题不能为空")
        @Size(max = 256, message = "需求标题不能超过 256 个字符")
        String title,
        @Size(max = 20000, message = "需求正文不能超过 20000 个字符")
        String description,
        String requirementType,
        String priority,
        Long parentId,
        Long ownerEmployeeId,
        LocalDate dueDate,
        Map<String, String> customFields,
        Long templateId,
        @Size(max = 10000, message = "验收标准不能超过 10000 个字符")
        String acceptanceCriteria,
        Integer storyPoints) {

    /** 兼容旧 10 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateRequirementRequest(
            Long projectId,
            String title,
            String description,
            String requirementType,
            String priority,
            Long parentId,
            Long ownerEmployeeId,
            LocalDate dueDate,
            Map<String, String> customFields,
            Long templateId) {
        this(projectId, title, description, requirementType, priority, parentId,
                ownerEmployeeId, dueDate, customFields, templateId, null, null);
    }

    /**
     * 转成应用层命令。
     *
     * <p>自定义字段的键解析由 {@code RequirementWebSupport.fieldValues} 完成，
     * 它在这里被调用而不是在控制器里——「同一个请求体只解析一次」。
     *
     * @param customFieldValues 已解析的自定义字段取值
     * @return 创建命令
     */
    public CreateRequirementCommand toCommand(Map<Long, String> customFieldValues) {
        return new CreateRequirementCommand(
                projectId,
                title,
                description,
                requirementType,
                priority,
                parentId,
                ownerEmployeeId,
                dueDate,
                customFieldValues,
                templateId,
                acceptanceCriteria,
                storyPoints);
    }
}
