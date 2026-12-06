package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.command.CreateTargetCommand;

/**
 * 新建部署目标请求体（{@code 04} §2.2 端点 5）。
 *
 * @param environmentId               环境
 * @param serverId                    M10 服务器
 * @param name                        名称
 * @param deployPath                  部署目录
 * @param preCheckCommand             前置检查命令（可空）
 * @param backupCommand               备份命令（可空）
 * @param deployCommand               部署命令（必填）
 * @param healthCheckCommand          健康检查命令（可空）
 * @param rollbackCommand             回滚命令（可空）
 * @param healthCheckRetries          健康检查重试（可空 → 3）
 * @param healthCheckIntervalSeconds  健康检查间隔（可空 → 5）
 * @param confirmed                   二次确认
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record SaveTargetRequest(
        Long environmentId,
        Long serverId,
        String name,
        String deployPath,
        String preCheckCommand,
        String backupCommand,
        String deployCommand,
        String healthCheckCommand,
        String rollbackCommand,
        Integer healthCheckRetries,
        Integer healthCheckIntervalSeconds,
        Boolean confirmed,
        Long projectId) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public SaveTargetRequest(
            Long environmentId,
            Long serverId,
            String name,
            String deployPath,
            String preCheckCommand,
            String backupCommand,
            String deployCommand,
            String healthCheckCommand,
            String rollbackCommand,
            Integer healthCheckRetries,
            Integer healthCheckIntervalSeconds,
            Boolean confirmed) {
        this(environmentId, serverId, name, deployPath, preCheckCommand, backupCommand,
                deployCommand, healthCheckCommand, rollbackCommand, healthCheckRetries,
                healthCheckIntervalSeconds, confirmed, null);
    }

    /** 转命令。 */
    public CreateTargetCommand toCommand() {
        return new CreateTargetCommand(
                environmentId,
                serverId,
                name,
                deployPath,
                preCheckCommand,
                backupCommand,
                deployCommand,
                healthCheckCommand,
                rollbackCommand,
                healthCheckRetries,
                healthCheckIntervalSeconds,
                confirmed,
                projectId);
    }
}
