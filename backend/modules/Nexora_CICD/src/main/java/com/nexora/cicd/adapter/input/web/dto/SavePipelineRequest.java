package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.CreatePipelineCommand;

/**
 * 新建流水线的请求体（{@code 04} §2.2 端点 7）。
 *
 * <p>⚠️ 本请求里**没有** parsed 快照 / 修订号 / 「已校验」标记的字段
 * （服务端解析与自增——形状即防线）。
 *
 * @param name           流水线名
 * @param repositoryId   归属仓库
 * @param yamlText       YAML 原文
 * @param triggers       触发配置（至少一种）
 * @param runnerServerId 执行目标（M10 服务器）
 * @param confirmed      二次确认
 */
public record SavePipelineRequest(
        String name,
        Long repositoryId,
        String yamlText,
        TriggersRequest triggers,
        Long runnerServerId,
        Boolean confirmed,
        Long projectId) {

    public SavePipelineRequest(
            String name,
            Long repositoryId,
            String yamlText,
            TriggersRequest triggers,
            Long runnerServerId,
            Boolean confirmed) {
        this(name, repositoryId, yamlText, triggers, runnerServerId, confirmed, null);
    }

    /** 转命令。 */
    public CreatePipelineCommand toCommand() {
        return new CreatePipelineCommand(
                name,
                repositoryId,
                yamlText,
                triggers == null ? null : triggers.toSpec(),
                runnerServerId,
                confirmed,
                projectId);
    }
}
