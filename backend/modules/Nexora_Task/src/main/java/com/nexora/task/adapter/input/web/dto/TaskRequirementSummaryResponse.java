package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.TaskRequirementSummaryQueryService.TaskRequirementSummary;

/** 需求关联任务的全量汇总响应。 */
public record TaskRequirementSummaryResponse(long total, long completed) {

    public static TaskRequirementSummaryResponse from(TaskRequirementSummary summary) {
        return new TaskRequirementSummaryResponse(summary.total(), summary.completed());
    }
}
