package com.nexora.task.application.command;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 创建任务的命令（对应 {@code POST /api/v1/tasks}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。{@code projectId} <strong>必填</strong>
 * ——任务必然属于一个项目（{@code 01-module-design.md} §4.3），
 * 因此没有 M07 的「无项目草稿」分支。
 *
 * <p>{@code reporterEmployeeId} 为空时由命令服务回落到创建人的员工标识
 * （{@code Task.create} 的既定行为）。
 *
 * @param projectId          所属项目（必填，必须可见且可写）
 * @param title              标题（必填，去空白后 1–256）
 * @param description        描述，可为 {@code null}（≤ 20000）
 * @param taskType           任务类型，可为 {@code null}（默认 {@code TASK}）
 * @param priority           优先级字典项 code，可为 {@code null}
 * @param parentId           父任务，可为 {@code null}（受层级策略六项校验）
 * @param assigneeEmployeeId 负责人，可为 {@code null}（必须是项目 ACTIVE 成员）
 * @param reporterEmployeeId 报告人，可为 {@code null}（默认 = 创建者）
 * @param cycleId            迭代，可为 {@code null}（必须属于该项目）
 * @param dueDate            截止日期，可为 {@code null}
 * @param estimatedHours     预估工时，可为 {@code null}（{@code [0, 10000]}）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateTaskCommand(
        long projectId,
        String title,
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
        String environment,
        String reproductionSteps,
        Integer storyPoints) {

    /** 兼容旧 11 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateTaskCommand(
            long projectId,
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
}
