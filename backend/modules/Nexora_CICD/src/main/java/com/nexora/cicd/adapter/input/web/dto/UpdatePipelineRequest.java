package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.UpdatePipelineCommand;

/**
 * 修改流水线的请求体（{@code 04} §2.2 端点 9 —— 「改定义 / 触发 / runner / 启停」）。
 *
 * <p>⚠️ **两条路径**（服务层分流）：给 {@code yamlText}（连同 triggers + runnerServerId）
 * = 定义保存（涨修订）；只给 {@code enabled} = 启停（不涨修订）；两者都缺 → 400。
 *
 * @param yamlText       YAML 原文（可空 = 不保存定义）
 * @param triggers       触发配置（保存定义时必给）
 * @param runnerServerId 执行目标（保存定义时必给）
 * @param enabled        启停（可空 = 不改）
 * @param version        期望版本（乐观锁）
 * @param confirmed      二次确认
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record UpdatePipelineRequest(
        String yamlText,
        TriggersRequest triggers,
        Long runnerServerId,
        Boolean enabled,
        Long version,
        Boolean confirmed,
        Long projectId,
        Boolean clearProject) {

    public UpdatePipelineRequest(
            String yamlText,
            TriggersRequest triggers,
            Long runnerServerId,
            Boolean enabled,
            Long version,
            Boolean confirmed) {
        this(yamlText, triggers, runnerServerId, enabled, version, confirmed, null, null);
    }

    /** 转命令。 */
    public UpdatePipelineCommand toCommand() {
        return new UpdatePipelineCommand(
                yamlText,
                triggers == null ? null : triggers.toSpec(),
                runnerServerId,
                enabled,
                version,
                confirmed,
                projectId,
                clearProject);
    }
}
