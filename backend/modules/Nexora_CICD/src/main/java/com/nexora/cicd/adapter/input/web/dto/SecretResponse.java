package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.SecretView;
import java.time.Instant;

/**
 * 秘密响应（{@code 04} §2.5 端点 21 —— **write-only：没有任何值字段**）。
 *
 * @param id         标识
 * @param key        键名
 * @param pipelineId 作用域（{@code null} = 租户级）
 * @param rotationNo 轮换号（写入新值 +1）
 * @param updatedAt  更新时间
 */
public record SecretResponse(long id, String key, Long pipelineId, int rotationNo, Instant updatedAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static SecretResponse from(SecretView view) {
        return new SecretResponse(
                view.id(), view.key(), view.pipelineId(), view.rotationNo(), view.updatedAt());
    }
}
