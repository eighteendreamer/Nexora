package com.nexora.cicd.api;

import java.time.Instant;

/**
 * 运行结果快照（{@code 01} D112 —— <strong>自包含</strong>：只引 JDK 类型）。
 *
 * <p>⚠️ {@code status} 是**字符串**（不是 domain 的枚举）——调用方不碰本模块的
 * domain 类型（自包含的理由：消费方不被拖进领域的版本漂移，照 M17 的
 * {@code QueryResultSnapshot} 逐字同款）。
 *
 * @param runId          运行标识
 * @param status         状态（{@code PENDING} / {@code RUNNING} / {@code SUCCEEDED} /
 *                       {@code FAILED} / {@code CANCELLED}）
 * @param revisionNo     定义版本（这条 run 当时用的修订）
 * @param failedStepName 失败步骤名（仅 {@code FAILED} 有值）
 * @param startedAt      开始时间（可空）
 * @param finishedAt     结束时间（可空）
 */
public record RunResultSnapshot(
        long runId,
        String status,
        int revisionNo,
        String failedStepName,
        Instant startedAt,
        Instant finishedAt) {
}
