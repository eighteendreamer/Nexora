package com.nexora.artifact.adapter.input.web.dto;

import com.nexora.artifact.application.RepositoryView;
import java.time.Instant;

/**
 * 仓库响应（{@code 04} §2.1 端点 1–3）。
 *
 * @param id            标识
 * @param name          名称
 * @param kind          类型
 * @param retentionDays 保留天数（`0` = 永久）
 * @param description   描述（可空）
 * @param enabled       启用态
 * @param artifactCount 在用制品数
 * @param expiredCount  已过期（待清理）数
 * @param version       版本（前端 PATCH 要回传）
 * @param createdAt     创建时间
 * @param updatedAt     更新时间
 */
public record RepositoryResponse(
        long id,
        String name,
        String kind,
        int retentionDays,
        String description,
        boolean enabled,
        long artifactCount,
        long expiredCount,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static RepositoryResponse from(RepositoryView view) {
        return new RepositoryResponse(
                view.id(),
                view.name(),
                view.kind(),
                view.retentionDays(),
                view.description(),
                view.enabled(),
                view.artifactCount(),
                view.expiredCount(),
                view.version(),
                view.createdAt(),
                view.updatedAt());
    }
}
