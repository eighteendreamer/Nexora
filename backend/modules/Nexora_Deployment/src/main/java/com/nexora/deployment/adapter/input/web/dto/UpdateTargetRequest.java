package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.command.UpdateTargetCommand;

/**
 * 修改部署目标请求体（{@code 04} §2.2 端点 7）。
 *
 * <p>⚠️⚠️ <strong>`null` = 不改</strong>，`""` = 清空<strong>可空段</strong>
 * （{@code MEMORY.md} 2.14）：两者混用会让「只改目录」的请求顺手抹掉五段命令。
 *
 * @param name                       新名称（可空 = 不改）
 * @param deployPath                 新目录（可空 = 不改）
 * @param preCheckCommand            前置检查（可空 = 不改；`""` = 清空）
 * @param backupCommand              备份（同上）
 * @param deployCommand              部署（同上，但 `""` → 400）
 * @param healthCheckCommand         健康检查（同上）
 * @param rollbackCommand            回滚（同上）
 * @param healthCheckRetries         重试（可空 = 不改）
 * @param healthCheckIntervalSeconds 间隔（可空 = 不改）
 * @param enabled                    启停（可空 = 不改 —— 幂等）
 * @param version                    期望版本（必填）
 * @param confirmed                  二次确认
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdateTargetRequest(
        String name,
        String deployPath,
        String preCheckCommand,
        String backupCommand,
        String deployCommand,
        String healthCheckCommand,
        String rollbackCommand,
        Integer healthCheckRetries,
        Integer healthCheckIntervalSeconds,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long projectId,
        Boolean clearProject) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public UpdateTargetRequest(
            String name,
            String deployPath,
            String preCheckCommand,
            String backupCommand,
            String deployCommand,
            String healthCheckCommand,
            String rollbackCommand,
            Integer healthCheckRetries,
            Integer healthCheckIntervalSeconds,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(name, deployPath, preCheckCommand, backupCommand, deployCommand, healthCheckCommand,
                rollbackCommand, healthCheckRetries, healthCheckIntervalSeconds, enabled, version,
                confirmed, null, null);
    }

    /** 转命令。 */
    public UpdateTargetCommand toCommand() {
        return new UpdateTargetCommand(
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
                confirmed,
                projectId,
                clearProject);
    }
}
