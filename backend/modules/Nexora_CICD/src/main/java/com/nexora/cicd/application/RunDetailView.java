package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.PipelineRun;
import java.time.Instant;

/**
 * 运行详情读模型（{@code 04} §2.3 端点 13 —— 快照字段 + 状态 + 取消位）。
 *
 * <p>⚠️ {@code cancelRequested} 让界面展示「**已请求取消**」（正在执行的步骤会跑完才停——
 * D106 的如实文案）；{@code runnerServerName} 经 M10 补齐（不可用 → {@code null}）。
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
 * @param cancelRequested      取消位
 * @param startedAt            开始时间（可空）
 * @param finishedAt           结束时间（可空）
 * @param retryOfRunId         重试链（可空）
 * @param createdAt            创建时间
 */
public record RunDetailView(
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
     * 由聚合转换。
     *
     * @param run              运行
     * @param runnerServerName M10 补齐的名称（可空）
     * @return 视图
     */
    public static RunDetailView from(PipelineRun run, String runnerServerName) {
        return new RunDetailView(
                run.id(),
                run.pipelineId(),
                run.pipelineNameSnapshot(),
                run.repositoryId(),
                run.revisionNo(),
                run.gitBranch(),
                run.commitSha(),
                run.runnerServerId(),
                runnerServerName,
                run.triggerKind().name(),
                run.triggeredBy(),
                run.status().name(),
                run.failedStepName(),
                run.cancelRequested(),
                run.startedAt(),
                run.finishedAt(),
                run.retryOfRunId(),
                run.createdAt());
    }
}
