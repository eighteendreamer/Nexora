package com.nexora.task.application.query;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 任务列表项读模型（任务池 / 项目内列表 / 缺陷列表 / 看板共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2。列表项含 {@code labelIds}
 * （<strong>只给 id</strong>，不给 name/color——标签的展示信息由前端用一次
 * {@code GET /api/v1/projects/{projectId}/labels} 的结果解析，避免 N+1）
 * 与 {@code actualHours}（派生值，来自工时求和）。
 *
 * <p><strong>刻意不含 {@code description}</strong>：它是 {@code varchar(20000)}，
 * 放进列表会让一次分页查询搬运几十万字符。
 *
 * @param id                 任务标识
 * @param code               任务编码
 * @param projectId          所属项目
 * @param title              标题
 * @param taskType           任务类型
 * @param status             状态
 * @param priority           优先级 code，可为 {@code null}
 * @param assigneeEmployeeId 负责人，可为 {@code null}
 * @param dueDate            截止日期，可为 {@code null}
 * @param estimatedHours     预估工时，可为 {@code null}
 * @param actualHours        实际工时（派生，来自工时求和）
 * @param labelIds           标签标识列表（只给 id）
 * @param cycleId            迭代标识，可为 {@code null}
 * @param updatedAt          更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskSummaryView(
        long id,
        String code,
        long projectId,
        String title,
        String taskType,
        String status,
        String priority,
        Long assigneeEmployeeId,
        LocalDate dueDate,
        BigDecimal estimatedHours,
        BigDecimal actualHours,
        List<Long> labelIds,
        Long cycleId,
        Instant updatedAt,
        String severity,
        String resolution,
        Integer storyPoints) {

    /** 兼容旧 14 参构造。 */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public TaskSummaryView(
            long id,
            String code,
            long projectId,
            String title,
            String taskType,
            String status,
            String priority,
            Long assigneeEmployeeId,
            LocalDate dueDate,
            BigDecimal estimatedHours,
            BigDecimal actualHours,
            List<Long> labelIds,
            Long cycleId,
            Instant updatedAt) {
        this(id, code, projectId, title, taskType, status, priority, assigneeEmployeeId, dueDate,
                estimatedHours, actualHours, labelIds, cycleId, updatedAt, null, null, null);
    }
}
