package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.PipelineTriggers;
import java.time.Instant;

/**
 * 流水线读模型（{@code 04} §2.2 端点 6 的行形状——含 {@code lastRun} 子对象）。
 *
 * <p>⚠️ 两个补齐字段：{@code repositoryName}（本模块自补齐）与 {@code runnerServerName}
 * （经 M10——**M10 不可用 → {@code null} + 信封的 {@code degradations}**，不 500）。
 *
 * @param id               标识
 * @param name             名称
 * @param repositoryId     归属仓库
 * @param repositoryName   仓库名（补齐）
 * @param triggers         触发配置（JSON 形状经领域对象的序列化声明）
 * @param runnerServerId   执行目标
 * @param runnerServerName 执行目标名（M10 补齐；不可用时 {@code null}）
 * @param enabled          启用态
 * @param version          乐观锁版本（行级动作要用）
 * @param revisionNo       当前修订号
 * @param lastRun          最近一次运行（{@code null} = 从未运行）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record PipelineView(
        long id,
        String name,
        long repositoryId,
        String repositoryName,
        PipelineTriggers triggers,
        long runnerServerId,
        String runnerServerName,
        boolean enabled,
        long version,
        int revisionNo,
        LastRun lastRun,
        Long projectId) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public PipelineView(
            long id,
            String name,
            long repositoryId,
            String repositoryName,
            PipelineTriggers triggers,
            long runnerServerId,
            String runnerServerName,
            boolean enabled,
            long version,
            int revisionNo,
            LastRun lastRun) {
        this(id, name, repositoryId, repositoryName, triggers, runnerServerId, runnerServerName,
                enabled, version, revisionNo, lastRun, null);
    }

    /**
     * 最近运行摘要（{@code 04} 端点 6 的定稿形状）。
     *
     * @param runId      运行标识
     * @param status     状态
     * @param createdAt  创建时间
     * @param finishedAt 结束时间（可空）
     */
    public record LastRun(long runId, String status, Instant createdAt, Instant finishedAt) {

        /**
         * 由聚合转换。
         *
         * @param run 运行
         * @return 摘要
         */
        public static LastRun from(PipelineRun run) {
            return new LastRun(
                    run.id(), run.status().name(), run.createdAt(), run.finishedAt());
        }
    }
}
