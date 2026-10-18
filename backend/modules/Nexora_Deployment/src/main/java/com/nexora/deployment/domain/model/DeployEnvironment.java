package com.nexora.deployment.domain.model;

import java.time.Instant;

/**
 * 部署环境聚合（{@code 02-domain-model.md} §二）。
 *
 * <p>环境 = 分组 + <strong>审批策略</strong>。它<strong>没有行为</strong>
 * （有行为的是 {@link DeployTarget}），因此也<strong>没有启用态、不可删</strong> ——
 * 「停用环境」会让「这条发布为什么不能再发」变得含糊（{@code 02} §2.3）。
 *
 * <h2>⚠️ `version` 是<strong>编辑冲突</strong>的乐观锁</h2>
 * <p>与发布单的「状态竞争」是两回事（后者用条件更新，{@code 02} §4.1）。
 * 两者混用会让「两个人同时改环境」与「两个人同时点开始执行」用同一种错误码，
 * 而它们的处置不同（前者刷新重试，后者不需要重试）。
 */
public final class DeployEnvironment {

    /** 描述上限（与库层 `varchar(200)` 同宽）。 */
    public static final int MAX_DESCRIPTION_LENGTH = 200;

    private final Long id;
    private final long tenantId;
    private final EnvironmentName name;
    private final ProtectionLevel protectionLevel;
    private final String description;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private DeployEnvironment(
            Long id,
            long tenantId,
            EnvironmentName name,
            ProtectionLevel protectionLevel,
            String description,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.name = name;
        this.protectionLevel = protectionLevel;
        this.description = description;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建环境。
     *
     * @param tenantId        租户
     * @param name            名称
     * @param protectionLevel 保护级别（可空 → `NORMAL`）
     * @param description     描述（可空）
     * @param now             时间
     * @return 聚合（`id` 为空、`version` = 0）
     */
    public static DeployEnvironment create(
            long tenantId,
            String name,
            ProtectionLevel protectionLevel,
            String description,
            Instant now) {
        return new DeployEnvironment(
                null,
                tenantId,
                EnvironmentName.of(name),
                protectionLevel == null ? ProtectionLevel.NORMAL : protectionLevel,
                normalizeDescription(description),
                0L,
                now,
                now);
    }

    /**
     * 从持久化状态恢复（仓储读回 —— 不再校验形状，库层 CHECK 已兜过）。
     *
     * @param id              标识
     * @param tenantId        租户
     * @param name            名称
     * @param protectionLevel 保护级别
     * @param description     描述
     * @param version         版本
     * @param createdAt       创建时间
     * @param updatedAt       更新时间
     * @return 聚合
     */
    public static DeployEnvironment restore(
            Long id,
            long tenantId,
            String name,
            ProtectionLevel protectionLevel,
            String description,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new DeployEnvironment(
                id,
                tenantId,
                new EnvironmentName(name),
                protectionLevel,
                description,
                version,
                createdAt,
                updatedAt);
    }

    /**
     * 改名。
     *
     * @param newName 新名称
     * @param now     时间
     * @return 新实例（`version` **不变** —— 由仓储的乐观锁更新涨）
     */
    public DeployEnvironment rename(String newName, Instant now) {
        return new DeployEnvironment(
                id,
                tenantId,
                EnvironmentName.of(newName),
                protectionLevel,
                description,
                version,
                createdAt,
                now);
    }

    /**
     * 改保护级别。
     *
     * <p>⚠️ `PROTECTED → NORMAL` 是「<strong>关掉审批</strong>」——
     * 允许（临时放行是真实需求），但服务层必须写审计（{@code 02} §2.2 不变式 3）。
     *
     * @param level 新级别
     * @param now   时间
     * @return 新实例
     */
    public DeployEnvironment changeProtection(ProtectionLevel level, Instant now) {
        return new DeployEnvironment(
                id,
                tenantId,
                name,
                level == null ? protectionLevel : level,
                description,
                version,
                createdAt,
                now);
    }

    /**
     * 改描述。
     *
     * @param text 新描述（可空 / 空白 → 清空）
     * @param now  时间
     * @return 新实例
     */
    public DeployEnvironment changeDescription(String text, Instant now) {
        return new DeployEnvironment(
                id, tenantId, name, protectionLevel, normalizeDescription(text), version, createdAt, now);
    }

    /**
     * 是否需要审批（= `PROTECTED`）。
     *
     * @return {@code true} 表示发布必须经他人审批
     */
    public boolean requiresApproval() {
        return protectionLevel.requiresApproval();
    }

    /**
     * 描述归一：空白 → {@code null}（库层用 `IS NULL` 表达「没有描述」）。
     *
     * @param text 原始值
     * @return 归一后的值
     */
    private static String normalizeDescription(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new com.nexora.core.common.exception.NexoraException(
                    com.nexora.core.common.exception.ErrorCode.BAD_REQUEST,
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

    /** @return 名称 */
    public EnvironmentName name() {
        return name;
    }

    /** @return 保护级别 */
    public ProtectionLevel protectionLevel() {
        return protectionLevel;
    }

    /** @return 描述（可空） */
    public String description() {
        return description;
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
