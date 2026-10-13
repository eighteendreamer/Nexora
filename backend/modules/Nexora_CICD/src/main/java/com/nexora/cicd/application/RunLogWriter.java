package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.RunLogKind;
import com.nexora.cicd.domain.model.RunLogSegment;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import java.time.Instant;

/**
 * 运行日志的段写入器（{@code RunOrchestrationService} 的协作类）。
 *
 * <h2>⚠️ 单写者模型：seq 在内存里递增</h2>
 * <p>本类**每个 run 一个实例**，由该 run 的唯一执行线程持有——因此 seq 不需要
 * 任何并发控制（库层的 {@code uk_ci_run_log_seq} 是防线，不是协调机制）。
 *
 * <p>⚠️ 调用方保证 {@code payload} **已脱敏**（{@code LogSanitizer.redact} 在写侧——
 * D105）；本类只负责编号与落库（顺序纪律的可见落点：脱敏 → 截断 → 这里）。
 */
public final class RunLogWriter {

    private final CiRunLogRepository runLogRepository;

    private final long tenantId;

    private final long runId;

    private int seq;

    /**
     * 构造（每个 run 一个实例）。
     *
     * @param runLogRepository 日志仓储
     * @param tenantId         租户
     * @param runId            运行
     */
    public RunLogWriter(CiRunLogRepository runLogRepository, long tenantId, long runId) {
        this.runLogRepository = runLogRepository;
        this.tenantId = tenantId;
        this.runId = runId;
    }

    /**
     * 追加一段（seq 自增）。
     *
     * @param kind      种类
     * @param stepName  步骤名（{@code RUN_META} 传 {@code null}）
     * @param payload   正文（**已脱敏**）
     * @param truncated 是否被截断
     */
    public void write(RunLogKind kind, String stepName, String payload, boolean truncated) {
        seq++;
        runLogRepository.insert(
                RunLogSegment.create(tenantId, runId, seq, kind, stepName, payload, truncated, Instant.now()));
    }
}
