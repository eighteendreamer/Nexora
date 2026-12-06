package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.PipelineRun;
import java.time.Instant;

/**
 * 运行读模型（{@code 04} §2.3 端点 12 的行形状）。
 *
 * @param id                   标识
 * @param pipelineId           流水线
 * @param pipelineNameSnapshot 名称快照（改名的既有判据——旧 run 不改史）
 * @param status               状态
 * @param triggerKind          触发来源
 * @param triggeredBy          触发者
 * @param revisionNo           定义版本
 * @param failedStepName       失败步骤名（可空）
 * @param startedAt            开始时间（可空）
 * @param finishedAt           结束时间（可空）
 * @param createdAt            创建时间
 */
public record RunView(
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
     * 由聚合转换。
     *
     * @param run 运行
     * @return 视图
     */
    public static RunView from(PipelineRun run) {
        return new RunView(
                run.id(),
                run.pipelineId(),
                run.pipelineNameSnapshot(),
                run.status().name(),
                run.triggerKind().name(),
                run.triggeredBy(),
                run.revisionNo(),
                run.gitBranch(),
                run.commitSha(),
                run.failedStepName(),
                run.startedAt(),
                run.finishedAt(),
                run.createdAt());
    }
}
