package com.nexora.artifact.application;

import com.nexora.artifact.domain.model.ArtifactRepository;
import java.time.Instant;

/**
 * 仓库视图（{@code 04} §2.1 端点 1–3）。
 *
 * <p>⚠️ {@code artifactCount} / {@code expiredCount} 是<b>装配时算出来的</b>（不是聚合字段）：
 * 它们跨聚合（要数制品），塞进 {@code ArtifactRepository} 会让「仓库」这个聚合
 * 依赖「制品」的规模。
 *
 * @param id             标识
 * @param name           名称
 * @param kind           类型（建时定死）
 * @param retentionDays  保留天数（`0` = 永久）
 * @param description    描述（可空）
 * @param enabled        启用态
 * @param artifactCount  在用制品数
 * @param expiredCount   已过期（待清理）的制品数
 * @param version        版本（前端 PATCH 要回传）
 * @param createdAt      创建时间
 * @param updatedAt      更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RepositoryView(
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
        Instant updatedAt,
        Long projectId) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public RepositoryView(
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
        this(id, name, kind, retentionDays, description, enabled, artifactCount, expiredCount,
                version, createdAt, updatedAt, null);
    }

    /** 由聚合 + 计数装配。 */
    public static RepositoryView of(
            ArtifactRepository repository, long artifactCount, long expiredCount) {
        return new RepositoryView(
                repository.id(),
                repository.name().value(),
                repository.kind().name(),
                repository.retentionDays(),
                repository.description(),
                repository.enabled(),
                artifactCount,
                expiredCount,
                repository.version(),
                repository.createdAt(),
                repository.updatedAt(),
                repository.projectId());
    }
}
