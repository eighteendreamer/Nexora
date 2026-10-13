package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.RunLogSegment;
import java.time.Instant;
import java.util.List;

/**
 * 运行日志仓储（append-only —— {@code 02-domain-model.md} §六；{@code 03} 表七）。
 *
 * <p>⚠️ **没有修改路径**：段只追加（{@code (run_id, seq)} 唯一），随 run 保留期删除。
 * 「先脱敏后落库」在**写侧**（D105）——本层不负责（唯一可查的证据：直查库的集成用例）。
 */
public interface CiRunLogRepository {

    /**
     * 追加一段。
     *
     * @param segment 段（payload **已脱敏**）
     * @return 落库后的段
     */
    RunLogSegment insert(RunLogSegment segment);

    /**
     * 取 run 的全部段（首屏——按 seq 升序）。
     *
     * @param tenantId 租户
     * @param runId    运行
     * @return 列表
     */
    List<RunLogSegment> findByRunId(long tenantId, long runId);

    /**
     * 增量拉取（轮询：只取 {@code seq > afterSeq} 的段——{@code 04} §3.3）。
     *
     * @param tenantId 租户
     * @param runId    运行
     * @param afterSeq 已读到的序号
     * @return 列表（按 seq 升序）
     */
    List<RunLogSegment> findByRunIdAfterSeq(long tenantId, long runId, int afterSeq);

    /**
     * 保留期清理（**epoch 算术判界**——逐租户）。
     *
     * @param tenantId 租户
     * @param cutoff   截止时间
     * @return 删除条数
     */
    long deleteCreatedBefore(long tenantId, Instant cutoff);
}
