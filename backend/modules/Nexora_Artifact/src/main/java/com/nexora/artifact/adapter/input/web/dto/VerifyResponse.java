package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.VerifyView;
import java.time.Instant;

/**
 * 核对响应（{@code 04} §3.6）。
 *
 * <p>⚠️ {@code ready} 是 {@link Boolean}：{@code null} = 核不了（OCI），
 * 与「核过了、结果 false」是两件事。
 *
 * @param id           制品标识
 * @param storageKey   存储键
 * @param objectStatus 对象状态
 * @param ready        是否就绪（{@code null} = 核不了）
 * @param checkedAt    核对时刻
 * @param hint         说明
 */
public record VerifyResponse(
        long id,
        String storageKey,
        String objectStatus,
        Boolean ready,
        Instant checkedAt,
        String hint) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static VerifyResponse from(VerifyView view) {
        return new VerifyResponse(
                view.id(),
                view.storageKey(),
                view.objectStatus(),
                view.ready(),
                view.checkedAt(),
                view.hint());
    }
}
