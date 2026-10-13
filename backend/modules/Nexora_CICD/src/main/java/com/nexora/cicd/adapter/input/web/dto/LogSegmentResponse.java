package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.LogSegmentView;
import java.time.Instant;

/**
 * 日志段响应（{@code 04} §3.3 —— {@code payload} **已脱敏**）。
 *
 * @param seq       序号
 * @param kind      种类
 * @param stepName  步骤名（{@code RUN_META} 为 {@code null}）
 * @param payload   正文（已脱敏）
 * @param truncated 是否被截断
 * @param createdAt 时间
 */
public record LogSegmentResponse(
        int seq, String kind, String stepName, String payload, boolean truncated, Instant createdAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static LogSegmentResponse from(LogSegmentView view) {
        return new LogSegmentResponse(
                view.seq(), view.kind(), view.stepName(), view.payload(), view.truncated(), view.createdAt());
    }
}
