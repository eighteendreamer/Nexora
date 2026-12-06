package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.RunView;
import java.time.Instant;

/**
 * 运行列表行响应（{@code 04} §2.3 端点 12）。
 *
 * @param id                   标识
 * @param pipelineId           流水线
 * @param pipelineNameSnapshot 名称快照
 * @param status               状态（五态）
 * @param triggerKind          触发来源（四值）
 * @param triggeredBy          触发者
 * @param revisionNo           定义版本
 * @param failedStepName       失败步骤名（可空）
 * @param startedAt            开始时间（可空）
 * @param finishedAt           结束时间（可空）
 * @param createdAt            创建时间
 */
public record RunResponse(
        long id,
        long pipelineId,
        String pipelineNameSnapshot,
        String status,
        String triggerKind,
        String triggeredBy,
        int revisionNo,
        String gitBranch,
        String commitSha,
        String failedStepName,
        Instant startedAt,
        Instant finishedAt,
        Instant createdAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static RunResponse from(RunView view) {
        return new RunResponse(
                view.id(),
                view.pipelineId(),
                view.pipelineNameSnapshot(),
                view.status(),
                view.triggerKind(),
                view.triggeredBy(),
                view.revisionNo(),
                view.gitBranch(),
                view.commitSha(),
                view.failedStepName(),
                view.startedAt(),
                view.finishedAt(),
                view.createdAt());
    }
}
