package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.RunQueryService;
import java.util.List;

/**
 * 日志增量响应（{@code 04} §3.3 —— 「一次拿到状态 + 新日志」）。
 *
 * @param segments     新段（{@code seq > afterSeq}）
 * @param runStatus    当前运行状态（前端据此决定是否继续轮询——终态停）
 * @param nextAfterSeq 下一轮的 {@code afterSeq}
 */
public record LogsResponse(List<LogSegmentResponse> segments, String runStatus, int nextAfterSeq) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static LogsResponse from(RunQueryService.LogsView view) {
        return new LogsResponse(
                view.segments().stream().map(LogSegmentResponse::from).toList(),
                view.runStatus(),
                view.nextAfterSeq());
    }
}
