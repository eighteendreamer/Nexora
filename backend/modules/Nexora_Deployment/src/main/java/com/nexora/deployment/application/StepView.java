package com.nexora.deployment.application;

import com.nexora.deployment.domain.model.DeploymentStep;
import java.time.Instant;

/**
 * 部署历史的一条（{@code 04} §3.4 的返回元素）。
 *
 * <h2>⚠️ `SKIPPED` 的 `exitCode` / `output` 都是 {@code null}</h2>
 * <p>不是 0 / 空串 ——「没跑」与「跑了但没输出」必须能区分
 * （{@code MEMORY.md} 5.7 的同族判据）。
 *
 * @param id         标识
 * @param stage      阶段
 * @param status     结果（`SUCCEEDED` / `FAILED` / `SKIPPED`）
 * @param exitCode   退出码（`SKIPPED` 为 {@code null}）
 * @param output     输出（`SKIPPED` 为 {@code null}；已按配置截断）
 * @param truncated  输出是否被截断
 * @param startedAt  开始
 * @param finishedAt 结束
 */
public record StepView(
        long id,
        String stage,
        String status,
        Integer exitCode,
        String output,
        boolean truncated,
        Instant startedAt,
        Instant finishedAt) {

    /**
     * 由聚合构造。
     *
     * @param step 记录
     * @return 视图
     */
    public static StepView of(DeploymentStep step) {
        return new StepView(
                step.id(),
                step.stage().name(),
                step.status().name(),
                step.exitCode(),
                step.output(),
                step.truncated(),
                step.startedAt(),
                step.finishedAt());
    }
}
