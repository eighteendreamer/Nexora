package com.nexora.task.application.command;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/**
 * 更新任务基本信息的命令（对应 {@code PATCH /api/v1/tasks/{taskId}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。{@code PATCH} 语义：
 * <strong>只有 {@code presentFields} 里列出的字段会被修改</strong>。
 *
 * <p><strong>刻意不含 {@code taskType} / {@code assigneeEmployeeId} / {@code parentId}</strong>：
 * 它们各有独立端点（{@code /type}、{@code /assignee}、{@code /parent}），
 * 因为它们的高危属性与二次确认要求不同——把它们藏进 {@code PATCH} 会让「高危」这个属性丢失。
 *
 * <p><strong>「不传」与「传 null」的区别</strong>由 {@code presentFields} 表达：
 * 字段不在集合里 = 不修改；在集合里且值为 {@code null} = 设为空。
 * 这个区分在请求 DTO 层用显式的 {@code clearXxx} 标志构造，不在本命令里判断。
 *
 * @param presentFields  被提供的字段名集合（{@code TaskEditor.FIELD_*} 常量）
 * @param title          新标题，可为 {@code null}
 * @param description    新描述，可为 {@code null}
 * @param priority       新优先级 code，可为 {@code null}
 * @param dueDate        新截止日期，可为 {@code null}
 * @param estimatedHours 新预估工时，可为 {@code null}
 * @param cycleId        新迭代，可为 {@code null}
 * @param version        乐观锁版本（必填）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateTaskCommand(
        Set<String> presentFields,
        String title,
        String description,
        String priority,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        Long cycleId,
        Long version,
        String severity,
        String resolution,
        String environment,
        String reproductionSteps,
        Integer storyPoints) {

    /** 兼容旧 8 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateTaskCommand(
            Set<String> presentFields,
            String title,
            String description,
            String priority,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            Long cycleId,
            Long version) {
        this(presentFields, title, description, priority, dueDate, estimatedHours, cycleId,
                version, null, null, null, null, null);
    }
}
