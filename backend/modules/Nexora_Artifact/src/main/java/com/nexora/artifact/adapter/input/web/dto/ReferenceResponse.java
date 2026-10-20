package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.ReferenceView;

/**
 * 引用响应（{@code 04} §3.5）。
 *
 * @param artifactId  制品标识
 * @param artifactRef 规范引用
 * @param hint        用法提示
 */
public record ReferenceResponse(long artifactId, String artifactRef, String hint) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static ReferenceResponse from(ReferenceView view) {
        return new ReferenceResponse(view.artifactId(), view.artifactRef(), view.hint());
    }
}
