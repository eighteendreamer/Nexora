package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskSummaryView;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 任务列表项响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2 的 {@code TaskListItem}。用于任务池、
 * 项目内任务列表、缺陷列表与看板——<strong>四处形状完全一致</strong>，
 * 由同一个读模型 {@code TaskSummaryView} 产出。
 *
 * <p><strong>刻意比详情少</strong>（契约 §3.2）：没有 {@code description}
 * （{@code varchar(20000)}，列表带上它会让响应体积失控），没有
 * {@code assigneeActive}（列表要批量调 {@code membersOf}，会引入 N+1）。
 *
 * <p><strong>{@code labelIds} 只给标识</strong>：标签的 {@code name} / {@code color}
 * 由前端用一次 {@code GET /api/v1/projects/{projectId}/labels} 的结果解析
 * ——避免 N+1（契约 §3.2）。
 *
 * <p><strong>{@code actualHours} 是派生值</strong>（工时求和），
 * 与详情里的同名字段同源。
 *
 * @param id                 任务标识
 * @param code               任务编码
 * @param projectId          所属项目标识
 * @param title              标题
 * @param taskType           类型
 * @param status             状态
 * @param priority           优先级编码，可为 {@code null}
 * @param assigneeEmployeeId 负责人员工标识，可为 {@code null}
 * @param dueDate            截止日期，可为 {@code null}
 * @param estimatedHours     预估工时，可为 {@code null}
 * @param actualHours        实际工时（工时求和），无记录时为 {@code null}
 * @param labelIds           标签标识集合
 * @param cycleId            迭代标识，可为 {@code null}
 * @param updatedAt          更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskSummaryResponse(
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

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskSummaryResponse from(TaskSummaryView view) {
        return new TaskSummaryResponse(
                view.id(),
                view.code(),
                view.projectId(),
                view.title(),
                view.taskType(),
                view.status(),
                view.priority(),
                view.assigneeEmployeeId(),
                view.dueDate(),
                view.estimatedHours(),
                view.actualHours(),
                view.labelIds(),
                view.cycleId(),
                view.updatedAt(),
                view.severity(),
                view.resolution(),
                view.storyPoints());
    }
}
