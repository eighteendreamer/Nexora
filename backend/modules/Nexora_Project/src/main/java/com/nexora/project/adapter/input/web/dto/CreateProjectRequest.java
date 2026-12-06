package com.nexora.project.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Map;

/**
 * 创建项目请求。
 *
 * <p>对应 {@code 04-api-contract.md} §2.1。
 *
 * <p><strong>没有 {@code tenantId}</strong>：租户一律取自服务端上下文
 * （契约 §1.2）。做成可传入的参数会让任何持有 {@code project:create} 的用户
 * 往别的租户建项目，而这类越权不会报错，只会静默串数据。
 *
 * <p><strong>{@code organizationId} 是「归属声明」而不是「上下文」</strong>
 * （契约 §1.4）：它必须存在、属于本租户、未停用，<strong>且落在当前用户的企业
 * 可见范围内</strong>。只校验「企业存在」会让数据范围是「本企业」的用户
 * 往别的企业注入项目——那个企业的人会看到，等于任何人都能往别的企业写数据。
 *
 * <p><strong>{@code customFields} 的键是字段标识的字符串形式</strong>（如 {@code "12"}）：
 * JSON 的对象键只能是字符串，而字段标识在库里是数字。声明成 {@code Map<Long, String>}
 * 会让 Jackson 在部分配置下把 {@code "12"} 解析失败或产生不可预期的键归一。
 * 控制器负责转成 {@code Map<Long, String>}，并在键不是数字时返回 400。
 *
 * @param organizationId 归属企业标识
 * @param code           项目编码（{@code ^[A-Z][A-Z0-9]{1,9}$}，服务端归一为大写）
 * @param name           项目名称（1–128）
 * @param description    描述（≤ 2000），可为 {@code null}
 * @param leadEmployeeId 负责人员工标识，可为 {@code null}（给出时自动成为 {@code OWNER} 成员）
 * @param startDate      计划开始日期，可为 {@code null}
 * @param targetDate     计划完成日期，可为 {@code null}
 * @param customFields   自定义字段取值（字段标识 → 值），可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateProjectRequest(
        @NotNull(message = "必须指定项目归属企业") Long organizationId,
        @NotBlank(message = "项目编码不能为空")
        @Pattern(
                regexp = "^[A-Za-z][A-Za-z0-9]{1,9}$",
                message = "项目编码必须以字母开头、由字母数字组成，长度 2–10")
        String code,
        @NotBlank(message = "项目名称不能为空")
        @Size(max = 128, message = "项目名称不能超过 128 个字符")
        String name,
        @Size(max = 2000, message = "项目描述不能超过 2000 个字符")
        String description,
        Long leadEmployeeId,
        LocalDate startDate,
        LocalDate targetDate,
        Map<String, String> customFields,
        @Size(max = 32, message = "项目研发模式不能超过 32 个字符")
        String projectType,
        @Size(max = 32, message = "项目健康度不能超过 32 个字符")
        String healthStatus,
        @Size(max = 512, message = "代码仓库地址不能超过 512 个字符")
        String repoUrl) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateProjectRequest(
            Long organizationId,
            String code,
            String name,
            String description,
            Long leadEmployeeId,
            LocalDate startDate,
            LocalDate targetDate,
            Map<String, String> customFields) {
        this(organizationId, code, name, description, leadEmployeeId, startDate, targetDate,
                customFields, null, null, null);
    }
}
