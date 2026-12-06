package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.TargetView;
import java.time.Instant;

/**
 * 部署目标响应（{@code 04} §2.2 端点 4 / 5 / 6 / 7）。
 *
 * <h2>⚠️ 五段命令<strong>原样回显</strong></h2>
 * <p>{@code 01} D215：命令对 {@code deployment:view} 可见 —— 它是「这次发布到底做了什么」
 * 的解释材料。写按钮按权限点<strong>不渲染</strong>，而不是把数据藏起来。
 *
 * @param id                        标识
 * @param environmentId             环境
 * @param environmentName           环境名
 * @param serverId                  M10 服务器
 * @param serverName                M10 服务器名（**可空** —— M10 不可用时为空）
 * @param name                      名称
 * @param deployPath                部署目录
 * @param preCheckCommand           前置检查命令（可空）
 * @param backupCommand             备份命令（可空）
 * @param deployCommand             部署命令
 * @param healthCheckCommand        健康检查命令（可空）
 * @param rollbackCommand           回滚命令（可空）
 * @param healthCheckRetries        健康检查重试
 * @param healthCheckIntervalSeconds 健康检查间隔（秒）
 * @param enabled                   启用态
 * @param version                   版本
 * @param createdAt                 创建时间
 * @param updatedAt                 更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TargetResponse(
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
    public TargetResponse(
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
     * 由视图转换。
     */
    public static TargetResponse from(TargetView view) {
        return new TargetResponse(
                view.id(),
                view.environmentId(),
                view.environmentName(),
                view.serverId(),
                view.serverName(),
                view.name(),
                view.deployPath(),
                view.preCheckCommand(),
                view.backupCommand(),
                view.deployCommand(),
                view.healthCheckCommand(),
                view.rollbackCommand(),
                view.healthCheckRetries(),
                view.healthCheckIntervalSeconds(),
                view.enabled(),
                view.version(),
                view.createdAt(),
                view.updatedAt(),
                view.projectId());
    }
}
