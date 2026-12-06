package com.nexora.deployment.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.deployment.domain.DeployErrorCode;
import java.time.Instant;

/**
 * 部署目标聚合（{@code 02-domain-model.md} §三）。
 *
 * <p>目标 = 一台 M10 服务器 + 一个部署目录 + <strong>五段命令</strong> + 健康检查参数。
 * 它是本模块<strong>唯一持有「在目标机上跑什么」</strong>的实体 ——
 * 改目标 = 改在目标机执行什么（{@code 05} §1.2 为什么它是最重的配置权限）。
 *
 * <h2>⚠️⚠️ `serverId` 只存 id，不建跨模块外键</h2>
 * <p>AGENTS.md：模块自持数据库对象。M10 的服务器被删掉后本表会留下<strong>悬空引用</strong> ——
 * 那不是数据损坏，而是「必须显式报错」的状态：执行前<strong>每次</strong>校验归属与存在
 * （{@code DEPLOY_SERVER_NOT_FOUND}），而不是在保存时假装它永远存在。
 *
 * <h2>⚠️ 健康检查的两个常量</h2>
 * <p>单次尝试 {@value #HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS} 秒（不借用 600 秒的部署超时）、
 * 总时长上限 {@value #MAX_HEALTH_CHECK_TOTAL_SECONDS} 秒 —— 见 {@link TargetLimits} 的类注释。
 */
public final class DeployTarget {

    /** 健康检查单次尝试超时（秒 —— 常量，不是配置键）。 */
    public static final int HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS = 30;

    /** 健康检查总时长上限（秒 —— §3.2 不变式 5 的右端）。 */
    public static final int MAX_HEALTH_CHECK_TOTAL_SECONDS = TargetLimits.HARD_MAX_TOTAL_SECONDS;

    /** 重试缺省。 */
    public static final int DEFAULT_HEALTH_RETRIES = 3;

    /** 间隔缺省（秒）。 */
    public static final int DEFAULT_HEALTH_INTERVAL_SECONDS = 5;

    private final Long id;
    private final long tenantId;
    private final long environmentId;
    private final long serverId;
    private final Long projectId;
    private final TargetName name;
    private final TargetPath deployPath;
    private final DeployCommand preCheckCommand;
    private final DeployCommand backupCommand;
    private final DeployCommand deployCommand;
    private final DeployCommand healthCheckCommand;
    private final DeployCommand rollbackCommand;
    private final int healthCheckRetries;
    private final int healthCheckIntervalSeconds;
    private final boolean enabled;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;
    private final Instant deletedAt;

    @SuppressWarnings("ParameterNumber")
    private DeployTarget(
            Long id,
            long tenantId,
            long environmentId,
            long serverId,
            Long projectId,
            TargetName name,
            TargetPath deployPath,
            DeployCommand preCheckCommand,
            DeployCommand backupCommand,
            DeployCommand deployCommand,
            DeployCommand healthCheckCommand,
            DeployCommand rollbackCommand,
            int healthCheckRetries,
            int healthCheckIntervalSeconds,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.environmentId = environmentId;
        this.serverId = serverId;
        this.projectId = projectId;
        this.name = name;
        this.deployPath = deployPath;
        this.preCheckCommand = preCheckCommand;
        this.backupCommand = backupCommand;
        this.deployCommand = deployCommand;
        this.healthCheckCommand = healthCheckCommand;
        this.rollbackCommand = rollbackCommand;
        this.healthCheckRetries = healthCheckRetries;
        this.healthCheckIntervalSeconds = healthCheckIntervalSeconds;
        this.enabled = enabled;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
    }

    /**
     * 新建目标。
     *
     * @param tenantId        租户
     * @param environmentId   环境
     * @param serverId        M10 服务器
     * @param name            名称
     * @param deployPath      部署目录
     * @param preCheck        前置检查命令（可空）
     * @param backup          备份命令（可空；⚠️ `PROTECTED` 环境的**发布**要求非空，此处不拦）
     * @param deploy          部署命令（**必填**）
     * @param healthCheck     健康检查命令（可空）
     * @param rollback        回滚命令（可空）
     * @param healthRetries   健康检查重试（可空 → 3）
     * @param healthInterval  健康检查间隔（可空 → 5）
     * @param limits          上限集合
     * @param now             时间
     * @return 聚合（`id` 空、`version` = 0、`enabled` = true）
     */
    @SuppressWarnings("ParameterNumber")
    public static DeployTarget create(
            long tenantId,
            long environmentId,
            long serverId,
            String name,
            String deployPath,
            String preCheck,
            String backup,
            String deploy,
            String healthCheck,
            String rollback,
            Integer healthRetries,
            Integer healthInterval,
            TargetLimits limits,
            Instant now) {
        return create(tenantId, environmentId, serverId, null, name, deployPath, preCheck, backup,
                deploy, healthCheck, rollback, healthRetries, healthInterval, limits, now);
    }

    @SuppressWarnings("ParameterNumber")
    public static DeployTarget create(
            long tenantId,
            long environmentId,
            long serverId,
            Long projectId,
            String name,
            String deployPath,
            String preCheck,
            String backup,
            String deploy,
            String healthCheck,
            String rollback,
            Integer healthRetries,
            Integer healthInterval,
            TargetLimits limits,
            Instant now) {
        int retries = healthRetries == null ? DEFAULT_HEALTH_RETRIES : healthRetries;
        int interval = healthInterval == null ? DEFAULT_HEALTH_INTERVAL_SECONDS : healthInterval;
        requireHealthParams(retries, interval, limits);
        return new DeployTarget(
                null,
                tenantId,
                environmentId,
                serverId,
                projectId != null && projectId > 0 ? projectId : null,
                TargetName.of(name),
                TargetPath.of(deployPath),
                DeployCommand.optional(preCheck, "前置检查命令", limits.maxCommandLength()),
                DeployCommand.optional(backup, "备份命令", limits.maxCommandLength()),
                DeployCommand.required(deploy, "部署命令", limits.maxCommandLength()),
                DeployCommand.optional(healthCheck, "健康检查命令", limits.maxCommandLength()),
                DeployCommand.optional(rollback, "回滚命令", limits.maxCommandLength()),
                retries,
                interval,
                true,
                0L,
                now,
                now,
                null);
    }

    /**
     * 从持久化状态恢复（仓储读回 —— 不再校验形状）。
     *
     * @param id              标识
     * @param tenantId        租户
     * @param environmentId   环境
     * @param serverId        服务器
     * @param name            名称
     * @param deployPath      部署目录
     * @param preCheck        前置检查命令
     * @param backup          备份命令
     * @param deploy          部署命令
     * @param healthCheck     健康检查命令
     * @param rollback        回滚命令
     * @param healthRetries   重试
     * @param healthInterval  间隔
     * @param enabled         启用态
     * @param version         版本
     * @param createdAt       创建时间
     * @param updatedAt       更新时间
     * @param deletedAt       软删时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static DeployTarget restore(
            Long id,
            long tenantId,
            long environmentId,
            long serverId,
            String name,
            String deployPath,
            String preCheck,
            String backup,
            String deploy,
            String healthCheck,
            String rollback,
            int healthRetries,
            int healthInterval,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return restore(id, tenantId, environmentId, serverId, null, name, deployPath, preCheck,
                backup, deploy, healthCheck, rollback, healthRetries, healthInterval, enabled,
                version, createdAt, updatedAt, deletedAt);
    }

    @SuppressWarnings("ParameterNumber")
    public static DeployTarget restore(
            Long id,
            long tenantId,
            long environmentId,
            long serverId,
            Long projectId,
            String name,
            String deployPath,
            String preCheck,
            String backup,
            String deploy,
            String healthCheck,
            String rollback,
            int healthRetries,
            int healthInterval,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt,
            Instant deletedAt) {
        return new DeployTarget(
                id,
                tenantId,
                environmentId,
                serverId,
                projectId,
                new TargetName(name),
                new TargetPath(deployPath),
                DeployCommand.restore(preCheck),
                DeployCommand.restore(backup),
                DeployCommand.restore(deploy),
                DeployCommand.restore(healthCheck),
                DeployCommand.restore(rollback),
                healthRetries,
                healthInterval,
                enabled,
                version,
                createdAt,
                updatedAt,
                deletedAt);
    }

    /**
     * 全量替换（`PATCH` 的语义：<strong>`null` = 不改</strong>，`""` = 清空可空段）。
     *
     * <p>⚠️⚠️ 这是 {@code MEMORY.md} 2.14 的落点：`null` 表示「这个字段没提交」，
     * <strong>不是</strong>「把它清空」—— 两者混用会让「只改目录」的请求顺手抹掉五段命令。
     * 清空一个<strong>可空段</strong>的表达方式是提交<strong>空串</strong>；
     * 清空<strong>必填的 `deployCommand`</strong> 是 400（它没有「没有」这个状态）。
     *
     * @param newName         新名称（`null` = 不改）
     * @param newPath         新目录（`null` = 不改）
     * @param newPreCheck     前置检查（`null` = 不改；`""` = 清空）
     * @param newBackup       备份（同上）
     * @param newDeploy       部署（同上，但 `""` → 400）
     * @param newHealthCheck  健康检查（同上）
     * @param newRollback     回滚（同上）
     * @param newRetries      重试（`null` = 不改）
     * @param newInterval     间隔（`null` = 不改）
     * @param limits          上限集合
     * @param now             时间
     * @return 新实例（`version` 不变 —— 由仓储的乐观锁更新涨）
     */
    @SuppressWarnings("ParameterNumber")
    public DeployTarget update(
            String newName,
            String newPath,
            String newPreCheck,
            String newBackup,
            String newDeploy,
            String newHealthCheck,
            String newRollback,
            Integer newRetries,
            Integer newInterval,
            TargetLimits limits,
            Instant now) {
        int retries = newRetries == null ? healthCheckRetries : newRetries;
        int interval = newInterval == null ? healthCheckIntervalSeconds : newInterval;
        requireHealthParams(retries, interval, limits);
        return new DeployTarget(
                id,
                tenantId,
                environmentId,
                serverId,
                projectId,
                newName == null ? name : TargetName.of(newName),
                newPath == null ? deployPath : TargetPath.of(newPath),
                newPreCheck == null
                        ? preCheckCommand
                        : DeployCommand.optional(newPreCheck, "前置检查命令", limits.maxCommandLength()),
                newBackup == null
                        ? backupCommand
                        : DeployCommand.optional(newBackup, "备份命令", limits.maxCommandLength()),
                newDeploy == null
                        ? deployCommand
                        : DeployCommand.required(newDeploy, "部署命令", limits.maxCommandLength()),
                newHealthCheck == null
                        ? healthCheckCommand
                        : DeployCommand.optional(
                                newHealthCheck, "健康检查命令", limits.maxCommandLength()),
                newRollback == null
                        ? rollbackCommand
                        : DeployCommand.optional(newRollback, "回滚命令", limits.maxCommandLength()),
                retries,
                interval,
                enabled,
                version,
                createdAt,
                now,
                deletedAt);
    }

    /** 更新关联项目标识。 */
    public DeployTarget withProject(Long newProjectId, Instant now) {
        Long normalized = newProjectId != null && newProjectId > 0 ? newProjectId : null;
        if (java.util.Objects.equals(this.projectId, normalized)) {
            return this;
        }
        return new DeployTarget(
                id, tenantId, environmentId, serverId, normalized, name, deployPath,
                preCheckCommand, backupCommand, deployCommand, healthCheckCommand, rollbackCommand,
                healthCheckRetries, healthCheckIntervalSeconds, enabled, version,
                createdAt, now, deletedAt);
    }

    /**
     * 启用 / 停用（幂等 —— 已经是目标态时返回自身，时间不推进）。
     */
    public DeployTarget setEnabled(boolean target, Instant now) {
        if (enabled == target) {
            return this;
        }
        return new DeployTarget(
                id,
                tenantId,
                environmentId,
                serverId,
                projectId,
                name,
                deployPath,
                preCheckCommand,
                backupCommand,
                deployCommand,
                healthCheckCommand,
                rollbackCommand,
                healthCheckRetries,
                healthCheckIntervalSeconds,
                target,
                version,
                createdAt,
                now,
                deletedAt);
    }

    /**
     * 软删（发布历史保留 —— 历史里存了 `target_name_snapshot`）。
     *
     * @param now 时间
     * @return 新实例
     */
    public DeployTarget softDelete(Instant now) {
        return new DeployTarget(
                id,
                tenantId,
                environmentId,
                serverId,
                projectId,
                name,
                deployPath,
                preCheckCommand,
                backupCommand,
                deployCommand,
                healthCheckCommand,
                rollbackCommand,
                healthCheckRetries,
                healthCheckIntervalSeconds,
                enabled,
                version,
                createdAt,
                now,
                now);
    }

    /**
     * 是否已软删。
     *
     * @return {@code true} 表示已删
     */
    public boolean deleted() {
        return deletedAt != null;
    }

    /**
     * 是否可发起新发布（启用且未软删）。
     *
     * @return {@code true} 表示可用
     */
    public boolean releasable() {
        return enabled && !deleted();
    }

    /**
     * 是否有备份命令（`PROTECTED` 环境的发起前校验用 —— D204）。
     *
     * @return {@code true} 表示配了备份
     */
    public boolean hasBackupCommand() {
        return backupCommand != null;
    }

    /**
     * 是否有健康检查命令（空 = 不做健康检查）。
     *
     * @return {@code true} 表示配了健康检查
     */
    public boolean hasHealthCheck() {
        return healthCheckCommand != null;
    }

    /**
     * 是否有回滚命令（空 = 失败后不自动回滚，直接 `FAILED`）。
     *
     * @return {@code true} 表示配了回滚
     */
    public boolean hasRollbackCommand() {
        return rollbackCommand != null;
    }

    /**
     * 健康检查参数不变式（§3.2 不变式 4 与 5）。
     *
     * <p>⚠️ 即使 `healthCheckCommand` 为空也要校验（不变式 6）——
     * 这两个值要被序列化与展示，给默认值而不是「无所谓」。
     *
     * @param retries 重试
     * @param interval 间隔
     * @param limits  上限集合
     */
    private static void requireHealthParams(int retries, int interval, TargetLimits limits) {
        if (retries < 1 || retries > limits.maxHealthCheckRetries()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_HEALTH_INVALID,
                    "健康检查重试次数必须在 1–" + limits.maxHealthCheckRetries() + " 之间");
        }
        if (interval < 1 || interval > limits.maxHealthCheckIntervalSeconds()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_HEALTH_INVALID,
                    "健康检查间隔必须在 1–" + limits.maxHealthCheckIntervalSeconds() + " 秒之间");
        }
        long total = (long) retries * (HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS + interval);
        if (total > limits.maxHealthCheckTotalSeconds()) {
            throw new NexoraException(
                    DeployErrorCode.DEPLOY_TARGET_HEALTH_INVALID,
                    "健康检查最长耗时 " + total + " 秒，超过上限 "
                            + limits.maxHealthCheckTotalSeconds()
                            + " 秒（单次尝试 " + HEALTH_CHECK_ATTEMPT_TIMEOUT_SECONDS
                            + " 秒 + 间隔）—— 请减少重试次数或缩短间隔");
        }
    }

    /** @return 标识（新建时为 {@code null}） */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 环境 */
    public long environmentId() {
        return environmentId;
    }

    /** @return M10 服务器 */
    public long serverId() {
        return serverId;
    }

    /** @return 关联项目标识（可空） */
    public Long projectId() {
        return projectId;
    }

    /** @return 名称 */
    public TargetName name() {
        return name;
    }

    /** @return 部署目录 */
    public TargetPath deployPath() {
        return deployPath;
    }

    /** @return 前置检查命令（可空） */
    public DeployCommand preCheckCommand() {
        return preCheckCommand;
    }

    /** @return 备份命令（可空） */
    public DeployCommand backupCommand() {
        return backupCommand;
    }

    /** @return 部署命令（必有） */
    public DeployCommand deployCommand() {
        return deployCommand;
    }

    /** @return 健康检查命令（可空） */
    public DeployCommand healthCheckCommand() {
        return healthCheckCommand;
    }

    /** @return 回滚命令（可空） */
    public DeployCommand rollbackCommand() {
        return rollbackCommand;
    }

    /** @return 健康检查重试 */
    public int healthCheckRetries() {
        return healthCheckRetries;
    }

    /** @return 健康检查间隔（秒） */
    public int healthCheckIntervalSeconds() {
        return healthCheckIntervalSeconds;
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

    /** @return 软删时间（可空） */
    public Instant deletedAt() {
        return deletedAt;
    }
}
