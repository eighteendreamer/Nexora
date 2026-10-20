package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.PurgeResultView;

/**
 * 批量清理响应（{@code 04} §2.3 端点 11）。
 *
 * <p>⚠️ 部分失败<b>不报错</b>：{@code failed} 是事实，不是异常。
 *
 * @param purged        成功软删的条数
 * @param failed        失败的条数
 * @param bytesRetained 字节是否仍在（恒 {@code true} —— 本模块不删字节）
 * @param hint          说明
 */
public record PurgeResponse(int purged, int failed, boolean bytesRetained, String hint) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static PurgeResponse from(PurgeResultView view) {
        return new PurgeResponse(view.purged(), view.failed(), view.bytesRetained(), view.hint());
    }
}
