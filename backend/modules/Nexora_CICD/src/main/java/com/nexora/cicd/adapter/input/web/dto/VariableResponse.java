package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.VariableView;
import java.time.Instant;

/**
 * 变量响应（{@code 04} §2.5 端点 18 —— **含值**，变量是明文）。
 *
 * @param id         标识
 * @param key        键名
 * @param pipelineId 作用域（{@code null} = 租户级）
 * @param value      值（明文）
 * @param updatedAt  更新时间
 */
public record VariableResponse(long id, String key, Long pipelineId, String value, Instant updatedAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static VariableResponse from(VariableView view) {
        return new VariableResponse(
                view.id(), view.key(), view.pipelineId(), view.value(), view.updatedAt());
    }
}
