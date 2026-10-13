package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.PipelineView;
import com.nexora.cicd.domain.model.PipelineTriggers;
import java.time.Instant;

/**
 * 流水线列表行响应（{@code 04} §2.2 端点 6 的行形状——含 {@code lastRun} 子对象）。
 *
 * @param id               标识
 * @param name             名称
 * @param repositoryId     归属仓库
 * @param repositoryName   仓库名（补齐）
 * @param triggers         触发配置（JSON 形状与请求一致）
 * @param runnerServerId   执行目标
 * @param runnerServerName 执行目标名（M10 补齐；不可用时 {@code null}）
 * @param enabled          启用态
 * @param version          乐观锁版本
 * @param revisionNo       当前修订号
 * @param lastRun          最近一次运行（{@code null} = 从未运行）
 */
public record PipelineResponse(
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
        LastRunResponse lastRun) {

    /**
     * 最近运行摘要（{@code 04} 端点 6 的定稿形状）。
     *
     * @param runId      运行标识
     * @param status     状态
     * @param createdAt  创建时间
     * @param finishedAt 结束时间（可空）
     */
    public record LastRunResponse(long runId, String status, Instant createdAt, Instant finishedAt) {

        /**
         * 由视图转换。
         *
         * @param lastRun 视图
         * @return 响应
         */
        public static LastRunResponse from(PipelineView.LastRun lastRun) {
            return new LastRunResponse(
                    lastRun.runId(), lastRun.status(), lastRun.createdAt(), lastRun.finishedAt());
        }
    }

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static PipelineResponse from(PipelineView view) {
        return new PipelineResponse(
                view.id(),
                view.name(),
                view.repositoryId(),
                view.repositoryName(),
                view.triggers(),
                view.runnerServerId(),
                view.runnerServerName(),
                view.enabled(),
                view.version(),
                view.revisionNo(),
                view.lastRun() == null ? null : LastRunResponse.from(view.lastRun()));
    }
}
