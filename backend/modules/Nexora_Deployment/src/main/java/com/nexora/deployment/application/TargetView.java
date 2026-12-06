package com.nexora.deployment.application;

import com.nexora.deployment.domain.model.DeployCommand;
import com.nexora.deployment.domain.model.DeployTarget;
import java.time.Instant;

/**
 * 部署目标的对外视图（{@code 04} §2.2 端点 4 / 6 的返回元素）。
 *
 * <h2>⚠️⚠️ 五段命令<strong>原样回显</strong></h2>
 * <p>{@code 01} D215：命令对 {@code deployment:view} <strong>可见</strong> ——
 * 它是「这次发布到底做了什么」的解释材料（与 M14 的 YAML 只读档同一判据：
 * <strong>看得见结果、但不该动它</strong>）。写按钮按权限点<strong>不渲染</strong>，
 * 而不是把数据藏起来。
 *
 * <h2>⚠️ {@code serverName} 可空 = M10 不可用（读可降级）</h2>
 * <p>与 M14 的 {@code runnerServerName} 同款：M10 缺失时字段为空 + 顶层
 * {@code degradations}，而不是整个列表 500。
 *
 * @param id                     标识
 * @param environmentId          环境
 * @param environmentName        环境名
 * @param serverId               M10 服务器
 * @param serverName             M10 服务器名（**可空** —— M10 不可用时为空）
 * @param name                   名称
 * @param deployPath             部署目录
 * @param preCheckCommand        前置检查命令（可空）
 * @param backupCommand          备份命令（可空）
 * @param deployCommand          部署命令
 * @param healthCheckCommand     健康检查命令（可空）
 * @param rollbackCommand        回滚命令（可空）
 * @param healthCheckRetries     健康检查重试
 * @param healthCheckIntervalSeconds 健康检查间隔（秒）
 * @param enabled                启用态
 * @param version                版本（乐观锁）
 * @param createdAt              创建时间
 * @param updatedAt              更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TargetView(
        long id,
        long environmentId,
        String environmentName,
        long serverId,
        String serverName,
        String name,
        String deployPath,
        String preCheckCommand,
        String backupCommand,
        String deployCommand,
        String healthCheckCommand,
        String rollbackCommand,
        int healthCheckRetries,
        int healthCheckIntervalSeconds,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt,
        Long projectId) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public TargetView(
            long id,
            long environmentId,
            String environmentName,
            long serverId,
            String serverName,
            String name,
            String deployPath,
            String preCheckCommand,
            String backupCommand,
            String deployCommand,
            String healthCheckCommand,
            String rollbackCommand,
            int healthCheckRetries,
            int healthCheckIntervalSeconds,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this(id, environmentId, environmentName, serverId, serverName, name, deployPath,
                preCheckCommand, backupCommand, deployCommand, healthCheckCommand, rollbackCommand,
                healthCheckRetries, healthCheckIntervalSeconds, enabled, version, createdAt,
                updatedAt, null);
    }

    /**
     * 由聚合构造。
     */
    public static TargetView of(DeployTarget target, String environmentName, String serverName) {
        return new TargetView(
                target.id(),
                target.environmentId(),
                environmentName,
                target.serverId(),
                serverName,
                target.name().value(),
                target.deployPath().value(),
                valueOf(target.preCheckCommand()),
                valueOf(target.backupCommand()),
                valueOf(target.deployCommand()),
                valueOf(target.healthCheckCommand()),
                valueOf(target.rollbackCommand()),
                target.healthCheckRetries(),
                target.healthCheckIntervalSeconds(),
                target.enabled(),
                target.version(),
                target.createdAt(),
                target.updatedAt(),
                target.projectId());
    }

    /**
     * 命令文本（可空命令 → {@code null}）。
     *
     * @param command 命令
     * @return 文本或 {@code null}
     */
    private static String valueOf(DeployCommand command) {
        return command == null ? null : command.value();
    }
}
