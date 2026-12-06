package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.RunDetailView;
import java.time.Instant;

/**
 * 运行详情响应（{@code 04} §2.3 端点 13 —— 快照字段 + 状态 + {@code cancelRequested}）。
 *
 * @param id                   标识
 * @param pipelineId           流水线
 * @param pipelineNameSnapshot 名称快照
 * @param repositoryId         归属仓库
 * @param revisionNo           定义版本
 * @param runnerServerId       执行目标
 * @param runnerServerName     执行目标名（M10 补齐；不可用时 {@code null}）
 * @param triggerKind          触发来源
 * @param triggeredBy          触发者
 * @param status               状态
 * @param failedStepName       失败步骤名（可空）
 * @param cancelRequested      取消位（界面展示「已请求取消」）
 * @param startedAt            开始时间（可空）
 * @param finishedAt           结束时间（可空）
 * @param retryOfRunId         重试链（可空）
 * @param createdAt            创建时间
 */
public record RunDetailResponse(
        long id,
        long pipelineId,
        String pipelineNameSnapshot,
        long repositoryId,
        int revisionNo,
        String gitBranch,
        String commitSha,
        long runnerServerId,
        String runnerServerName,
        String triggerKind,
        String triggeredBy,
        String status,
        String failedStepName,
        boolean cancelRequested,
        Instant startedAt,
        Instant finishedAt,
        Long retryOfRunId,
        Instant createdAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static RunDetailResponse from(RunDetailView view) {
        return new RunDetailResponse(
                view.id(),
                view.pipelineId(),
                view.pipelineNameSnapshot(),
                view.repositoryId(),
                view.revisionNo(),
                view.gitBranch(),
                view.commitSha(),
                view.runnerServerId(),
                view.runnerServerName(),
                view.triggerKind(),
                view.triggeredBy(),
                view.status(),
                view.failedStepName(),
                view.cancelRequested(),
                view.startedAt(),
                view.finishedAt(),
                view.retryOfRunId(),
                view.createdAt());
    }
}
