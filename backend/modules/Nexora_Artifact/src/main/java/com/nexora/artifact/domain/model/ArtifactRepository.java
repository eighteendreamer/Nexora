package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 制品仓库聚合（{@code 02} §二）。
 *
 * <h2>⚠️ `kind` <strong>建时定死</strong>（{@code 01} D207）</h2>
 * <p>一个仓库里混 OCI 坐标与文件，会让「怎么下载」没有统一答案 ——
 * 因此本类**没有** `changeKind` 方法（`09` 有一条反射守卫断言这件事：
 * 方法不存在 = 形状保证，比「服务层记得别调」可靠）。
 *
 * <h2>⚠️ 不可删、只停用</h2>
 * <p>有制品引用（`MEMORY.md` 4.14）。停用 = 「不再往里放」，已登记的**仍可读可下载**。
 */
public final class ArtifactRepository {

    /** 描述上限（与库层 `varchar(200)` 同宽）。 */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private final Long id;
    private final long tenantId;
    private final Long projectId;
    private final RepositoryName name;
    private final ArtifactKind kind;
    private final int retentionDays;
    private final String description;
    private final boolean enabled;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    @SuppressWarnings("ParameterNumber")
    private ArtifactRepository(
            Long id,
            long tenantId,
            Long projectId,
            RepositoryName name,
            ArtifactKind kind,
            int retentionDays,
            String description,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.projectId = projectId;
        this.name = name;
        this.kind = kind;
        this.retentionDays = retentionDays;
        this.description = description;
        this.enabled = enabled;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建仓库。
     *
     * @param tenantId      租户
     * @param name          名称
     * @param kind          类型（必填 —— 建时定死）
     * @param retentionDays 保留天数（可空 → 0 = 永久）
     * @param description   描述（可空）
     * @param maxRetentionDays 保留期上限（配置，只能收紧）
     * @param now           时间
     * @return 聚合（`id` 空、`version` = 0、`enabled` = true）
     */
    public static ArtifactRepository create(
            long tenantId,
            String name,
            ArtifactKind kind,
            Integer retentionDays,
            String description,
            int maxRetentionDays,
            Instant now) {
        return create(tenantId, null, name, kind, retentionDays, description, maxRetentionDays, now);
    }

    @SuppressWarnings("ParameterNumber")
    public static ArtifactRepository create(
            long tenantId,
            Long projectId,
            String name,
            ArtifactKind kind,
            Integer retentionDays,
            String description,
            int maxRetentionDays,
            Instant now) {
        if (kind == null) {
            throw ArtifactShapes.badRequest("必须指定仓库类型（OCI 或 FILE）");
        }
        return new ArtifactRepository(
                null,
                tenantId,
                projectId != null && projectId > 0 ? projectId : null,
                RepositoryName.of(name),
                kind,
                requireRetention(retentionDays, maxRetentionDays),
                normalizeDescription(description),
                true,
                0L,
                now,
                now);
    }

    /**
     * 从持久化状态恢复（仓储读回 —— 不再校验形状）。
     *
     * @param id            标识
     * @param tenantId      租户
     * @param name          名称
     * @param kind          类型
     * @param retentionDays 保留天数
     * @param description   描述
     * @param enabled       启用态
     * @param version       版本
     * @param createdAt     创建时间
     * @param updatedAt     更新时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static ArtifactRepository restore(
            Long id,
            long tenantId,
            String name,
            ArtifactKind kind,
            int retentionDays,
            String description,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return restore(id, tenantId, null, name, kind, retentionDays, description, enabled,
                version, createdAt, updatedAt);
    }

    @SuppressWarnings("ParameterNumber")
    public static ArtifactRepository restore(
            Long id,
            long tenantId,
            Long projectId,
            String name,
            ArtifactKind kind,
            int retentionDays,
            String description,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new ArtifactRepository(
                id, tenantId, projectId, new RepositoryName(name), kind, retentionDays, description,
                enabled, version, createdAt, updatedAt);
    }

    /** 改名。 */
    public ArtifactRepository rename(String newName, Instant now) {
        return new ArtifactRepository(
                id, tenantId, projectId, RepositoryName.of(newName), kind, retentionDays,
                description, enabled, version, createdAt, now);
    }

    /** 改保留期。 */
    public ArtifactRepository changeRetention(int newDays, int maxRetentionDays, Instant now) {
        return new ArtifactRepository(
                id, tenantId, projectId, name, kind, requireRetention(newDays, maxRetentionDays),
                description, enabled, version, createdAt, now);
    }

    /** 改描述。 */
    public ArtifactRepository changeDescription(String text, Instant now) {
        return new ArtifactRepository(
                id, tenantId, projectId, name, kind, retentionDays, normalizeDescription(text),
                enabled, version, createdAt, now);
    }

    /** 改关联项目。 */
    public ArtifactRepository withProject(Long newProjectId, Instant now) {
        Long normalized = newProjectId != null && newProjectId > 0 ? newProjectId : null;
        if (java.util.Objects.equals(this.projectId, normalized)) {
            return this;
        }
        return new ArtifactRepository(
                id, tenantId, normalized, name, kind, retentionDays, description,
                enabled, version, createdAt, now);
    }

    /** 启用 / 停用（幂等）。 */
    public ArtifactRepository setEnabled(boolean target, Instant now) {
        if (enabled == target) {
            return this;
        }
        return new ArtifactRepository(
                id, tenantId, projectId, name, kind, retentionDays, description, target, version,
                createdAt, now);
    }

    /**
     * 某制品的过期时间（`created_at + retention_days`）。
     *
     * <p>⚠️ **派生值** —— `retentionDays == 0` 表示**永久**，返回 {@code null}
     * （不是「1970 年」）。
     *
     * @param artifactCreatedAt 制品的登记时间
     * @return 过期时间或 {@code null}（永久）
     */
    public Instant expiresAtFor(Instant artifactCreatedAt) {
        return retentionDays == 0 ? null : artifactCreatedAt.plusSeconds(retentionDays * 86400L);
    }

    /**
     * 某制品此刻是否已过期。
     *
     * @param artifactCreatedAt 登记时间
     * @param now               当前时间
     * @return {@code true} 表示已过期
     */
    public boolean isExpired(Instant artifactCreatedAt, Instant now) {
        Instant expiresAt = expiresAtFor(artifactCreatedAt);
        return expiresAt != null && expiresAt.isBefore(now);
    }

    /**
     * 过期<b>截止时刻</b>（{@code created_at < 它} 即过期）。
     *
     * <p>⚠️ 这是 {@link #expiresAtFor} 的<b>等价变形</b>，为查询层准备：
     * SQL 里表达「{@code created_at + 保留期 < now}」要跨表取保留期，
     * 而「{@code created_at < now - 保留期}」是一个<b>常量右端</b>，
     * 可以变成一个索引友好的条件。
     * <p>两者必须<b>同源</b>（{@code MEMORY.md} 1.8①）—— 因此都从 {@code retentionDays} 出发，
     * 且这里刻意复用同一个减法，避免「一处按 86400 秒、一处按 24 小时」的漂移。
     *
     * @param now 当前时间
     * @return 截止时刻；{@code null} = 永久保留（不存在过期）
     */
    public Instant expiredBefore(Instant now) {
        return retentionDays == 0 ? null : now.minusSeconds(retentionDays * 86400L);
    }

    /** 保留期校验（`[0, max]`；⚠️ 硬上限 3650 是常量，配置只能收紧）。 */
    private static int requireRetention(Integer days, int maxRetentionDays) {
        int value = days == null ? 0 : days;
        int effective = maxRetentionDays <= 0
                ? MAX_RETENTION_DAYS
                : Math.min(maxRetentionDays, MAX_RETENTION_DAYS);
        if (value < 0 || value > effective) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_RETENTION_INVALID,
                    "保留天数必须在 0（永久）到 " + effective + " 之间，实际：" + value);
        }
        return value;
    }

    /** 保留期硬上限（10 年 —— 与库层 `ck_artifact_repo_retention` 同值）。 */
    public static final int MAX_RETENTION_DAYS = 3650;

    /** 描述归一：空白 → {@code null}（库层用 `IS NULL` 表达「没有描述」）。 */
    private static String normalizeDescription(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw ArtifactShapes.badRequest(
                    "描述不能超过 " + MAX_DESCRIPTION_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        return trimmed;
    }

    /** @return 标识（新建时为 {@code null}） */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 关联项目标识（可空） */
    public Long projectId() {
        return projectId;
    }

    /** @return 名称 */
    public RepositoryName name() {
        return name;
    }

    /** @return 类型（建时定死） */
    public ArtifactKind kind() {
        return kind;
    }

    /** @return 保留天数（`0` = 永久） */
    public int retentionDays() {
        return retentionDays;
    }

    /** @return 描述（可空） */
    public String description() {
        return description;
    }

    /** @return 启用态 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 版本（乐观锁） */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }
}
