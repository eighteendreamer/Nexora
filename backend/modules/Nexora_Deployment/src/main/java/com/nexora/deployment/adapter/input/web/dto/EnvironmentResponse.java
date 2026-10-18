package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.EnvironmentView;
import java.time.Instant;

/**
 * 环境响应（{@code 04} §2.1 端点 1 / 2 / 3）。
 *
 * @param id              标识
 * @param name            名称
 * @param protectionLevel 保护级别
 * @param description     描述（可空）
 * @param targetCount     该环境下的目标数
 * @param version         版本（前端 PATCH 要回传）
 * @param createdAt       创建时间
 * @param updatedAt       更新时间
 */
public record EnvironmentResponse(
        long id,
        String name,
        String protectionLevel,
        String description,
        long targetCount,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static EnvironmentResponse from(EnvironmentView view) {
        return new EnvironmentResponse(
                view.id(),
                view.name(),
                view.protectionLevel(),
                view.description(),
                view.targetCount(),
                view.version(),
                view.createdAt(),
                view.updatedAt());
    }
}
