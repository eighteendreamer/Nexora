package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.CreateTaskCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 创建任务 / 缺陷请求。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。
 *
 * <p><strong>没有 {@code tenantId}</strong>：租户一律取自服务端上下文
 * （{@code TaskAccessGuard} 读取 {@code TenantContext}）。做成可传入的参数会让任何
 * 持有 {@code task:create} 的用户往别的租户建任务，而这类越权不会报错，只会静默串数据。
 *
 * <p><strong>{@code projectId} 必填且必须可见 + 可写</strong>：任务是项目内的资源，
 * 无项目无处安放。可见性与归档判定在应用层（{@code TaskAccessGuard}），
 * 控制器只做形状转换。
 *
 * <p><strong>{@code taskType} / {@code priority} 是字符串而不是枚举</strong>：
 * 声明成枚举会让非法值在反序列化阶段被框架拒绝，错误信息来自框架而不是本模块的
 * 错误码体系。类型转换在应用层做一次（{@code TaskCommandService.parseType}）。
 * {@code priority} 是 M04 字典的 item code，合法性由应用层查字典判定。
 *
 * <p><strong>{@code estimatedHours} 用 {@code BigDecimal}</strong>：列类型是
 * {@code numeric(7,2)}，用 {@code double} 会引入二进制浮点的舍入误差
 * （{@code 02-domain-model.md} §2.2.5）。
 *
 * @param projectId          归属项目标识，必填
 * @param title              标题（1–256，非空白），必填
 * @param description        描述（≤ 20000），可为 {@code null}
 * @param taskType           类型（5 个取值之一），可为 {@code null}（默认 {@code TASK}）
 * @param priority           优先级编码，可为 {@code null}（提供时必须存在于 M04 的字典）
 * @param parentId           父任务标识，可为 {@code null}（必须是同项目且可见的任务）
 * @param assigneeEmployeeId 负责人员工标识，可为 {@code null}（必须是项目 ACTIVE 成员）
 * @param reporterEmployeeId 报告人员工标识，可为 {@code null}（默认 = 创建者）
 * @param cycleId            迭代标识，可为 {@code null}（必须属于 {@code projectId}）
 * @param dueDate            截止日期，可为 {@code null}
 * @param estimatedHours     预估工时（{@code [0, 10000]}），可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateTaskRequest(
        @NotNull(message = "任务必须归属一个项目")
        Long projectId,
        @NotBlank(message = "任务标题不能为空")
        @Size(max = 256, message = "任务标题不能超过 256 个字符")
        String title,
        @Size(max = 20000, message = "任务描述不能超过 20000 个字符")
        String description,
        String taskType,
        String priority,
        Long parentId,
        Long assigneeEmployeeId,
        Long reporterEmployeeId,
        Long cycleId,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        String severity,
        String resolution,
        @Size(max = 128, message = "复现环境不能超过 128 个字符")
        String environment,
        @Size(max = 10000, message = "复现步骤不能超过 10000 个字符")
        String reproductionSteps,
        Integer storyPoints) {

    /** 兼容旧 11 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateTaskRequest(
            Long projectId,
            String title,
            String description,
            String taskType,
            String priority,
            Long parentId,
            Long assigneeEmployeeId,
            Long reporterEmployeeId,
            Long cycleId,
            LocalDate dueDate,
            BigDecimal estimatedHours) {
        this(projectId, title, description, taskType, priority, parentId, assigneeEmployeeId,
                reporterEmployeeId, cycleId, dueDate, estimatedHours, null, null, null, null, null);
    }

    /**
     * 转成应用层命令。
     *
     * @return 创建命令
     */
    public CreateTaskCommand toCommand() {
        return new CreateTaskCommand(
                projectId,
                title,
                description,
                taskType,
                priority,
                parentId,
                assigneeEmployeeId,
                reporterEmployeeId,
                cycleId,
                dueDate,
                estimatedHours,
                severity,
                resolution,
                environment,
                reproductionSteps,
                storyPoints);
    }
}
