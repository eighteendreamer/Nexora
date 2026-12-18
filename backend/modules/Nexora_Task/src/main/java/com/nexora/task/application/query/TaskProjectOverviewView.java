package com.nexora.task.application.query;

import java.math.BigDecimal;
import java.util.List;

/** 项目任务概览读模型。 */
public record TaskProjectOverviewView(
        long total,
        long completed,
        BigDecimal completionRate,
        long overdue,
        List<AssigneeView> assignees) {

    /** 负责人汇总。 */
    public record AssigneeView(Long employeeId, String name, long total, long completed, long overdue) {}
}
