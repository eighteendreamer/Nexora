package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.RunLogSegment;
import java.time.Instant;

/**
 * 日志段读模型（{@code 04} §3.3 端点 14 的段形状）。
 *
 * @param seq       序号（前端按 {@code nextAfterSeq} 续拉）
 * @param kind      种类（四种）
 * @param stepName  步骤名（{@code RUN_META} 为 {@code null}）
 * @param payload   正文（**已脱敏**——D105 在写侧）
 * @param truncated 是否被截断（状态位不是错误）
 * @param createdAt 时间
 */
public record LogSegmentView(
        int seq, String kind, String stepName, String payload, boolean truncated, Instant createdAt) {

    /**
     * 由聚合转换。
     *
     * @param segment 段
     * @return 视图
     */
    public static LogSegmentView from(RunLogSegment segment) {
        return new LogSegmentView(
                segment.seq(),
                segment.kind().name(),
                segment.stepName(),
                segment.payload(),
                segment.truncated(),
                segment.createdAt());
    }
}
