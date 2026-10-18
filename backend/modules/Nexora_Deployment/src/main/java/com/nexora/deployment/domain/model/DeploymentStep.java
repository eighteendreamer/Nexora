package com.nexora.deployment.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import java.time.Instant;

/**
 * 部署历史的一条（append-only —— {@code 02-domain-model.md} §五）。
 *
 * <h2>⚠️ append-only 不是自觉，是<strong>形状保证</strong></h2>
 * <p>{@code DeploymentStepRepository} 接口上<strong>没有</strong> `update` / `delete`
 * 方法（{@code 09} 有一条守卫断言这件事）—— 「部署历史」一旦可改，
 * 它就不再是审计材料，而只是一张普通表。
 *
 * <h2>⚠️ `SKIPPED` 的两个空值不是「省略」</h2>
 * <p>没跑的那一段 `exitCode` / `output` 都是 {@code null}（不是 0 / 空串）——
 * 否则用户在历史里会看到一条「备份成功」，而实际上<strong>备份根本没执行</strong>。
 * 库层 {@code ck_deploy_step_skip_shape} 双向约束这条。
 *
 * @param id         标识
 * @param tenantId   租户
 * @param releaseId  发布
 * @param stage      阶段
 * @param status     结果
 * @param exitCode   退出码（`SKIPPED` 为 {@code null}）
 * @param output     输出（`SKIPPED` 为 {@code null}；非空时**已按配置截断**）
 * @param truncated  输出是否被截断
 * @param startedAt  开始
 * @param finishedAt 结束
 * @param createdAt  写入时间
 */
public record DeploymentStep(
        Long id,
        long tenantId,
        long releaseId,
        DeployStage stage,
        DeployStepStatus status,
        Integer exitCode,
        String output,
        boolean truncated,
        Instant startedAt,
        Instant finishedAt,
        Instant createdAt) {

    /** 通道异常时的哨兵退出码（M10 抛异常 = 命令可能没跑起来）。 */
    public static final int CHANNEL_FAILURE_EXIT_CODE = -1;

    /**
     * 构造（双向形状断言）。
     *
     * @param id         标识
     * @param tenantId   租户
     * @param releaseId  发布
     * @param stage      阶段
     * @param status     结果
     * @param exitCode   退出码
     * @param output     输出
     * @param truncated  是否截断
     * @param startedAt  开始
     * @param finishedAt 结束
     * @param createdAt  写入时间
     */
    public DeploymentStep {
        if (status == DeployStepStatus.SKIPPED) {
            if (exitCode != null || output != null || truncated) {
                throw new NexoraException(
                        DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                        "跳过的阶段不得带退出码 / 输出 / 截断位");
            }
        } else if (exitCode == null) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID,
                    "已执行的阶段必须带退出码");
        }
        if (finishedAt.isBefore(startedAt)) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_RELEASE_STATE_INVALID, "阶段结束时间早于开始时间");
        }
    }

    /**
     * 成功的一条。
     *
     * @param tenantId   租户
     * @param releaseId  发布
     * @param stage      阶段
     * @param exitCode   退出码（0）
     * @param output     输出（已截断）
     * @param truncated  是否截断
     * @param startedAt  开始
     * @param finishedAt 结束
     * @return 记录
     */
    public static DeploymentStep succeeded(
            long tenantId,
            long releaseId,
            DeployStage stage,
            int exitCode,
            String output,
            boolean truncated,
            Instant startedAt,
            Instant finishedAt) {
        return new DeploymentStep(
                null,
                tenantId,
                releaseId,
                stage,
                DeployStepStatus.SUCCEEDED,
                exitCode,
                output,
                truncated,
                startedAt,
                finishedAt,
                finishedAt);
    }

    /**
     * 失败的一条。
     *
     * @param tenantId   租户
     * @param releaseId  发布
     * @param stage      阶段
     * @param exitCode   退出码（通道异常用 {@link #CHANNEL_FAILURE_EXIT_CODE}）
     * @param output     输出（已截断）
     * @param truncated  是否截断
     * @param startedAt  开始
     * @param finishedAt 结束
     * @return 记录
     */
    public static DeploymentStep failed(
            long tenantId,
            long releaseId,
            DeployStage stage,
            int exitCode,
            String output,
            boolean truncated,
            Instant startedAt,
            Instant finishedAt) {
        return new DeploymentStep(
                null,
                tenantId,
                releaseId,
                stage,
                DeployStepStatus.FAILED,
                exitCode,
                output,
                truncated,
                startedAt,
                finishedAt,
                finishedAt);
    }

    /**
     * 跳过的一条（⚠️ 退出码与输出都是 {@code null}）。
     *
     * @param tenantId  租户
     * @param releaseId 发布
     * @param stage     阶段
     * @param at        时间（开始 = 结束）
     * @return 记录
     */
    public static DeploymentStep skipped(long tenantId, long releaseId, DeployStage stage, Instant at) {
        return new DeploymentStep(
                null, tenantId, releaseId, stage, DeployStepStatus.SKIPPED, null, null, false, at, at, at);
    }
}
