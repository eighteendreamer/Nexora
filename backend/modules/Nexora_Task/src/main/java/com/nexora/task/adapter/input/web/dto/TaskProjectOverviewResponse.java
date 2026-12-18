package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskProjectOverviewView;
import java.math.BigDecimal;
import java.util.List;

/** 项目任务概览响应。 */
public record TaskProjectOverviewResponse(
        long total,
        long completed,
        BigDecimal completionRate,
        long overdue,
        List<AssigneeResponse> assignees) {

    public static TaskProjectOverviewResponse from(TaskProjectOverviewView view) {
        return new TaskProjectOverviewResponse(
                view.total(), view.completed(), view.completionRate(), view.overdue(),
                view.assignees().stream()
                        .map(item -> new AssigneeResponse(
                                item.employeeId(), item.name(), item.total(),
                                item.completed(), item.overdue()))
                        .toList());
    }

    public record AssigneeResponse(
            Long employeeId, String name, long total, long completed, long overdue) {}
}
