package com.nexora.cicd.application.command;

/**
 * 新建流水线的命令（{@code 04} §2.2 端点 7）。
 *
 * <p>⚠️ 前端<strong>永不</strong>传：parsed 快照（服务端解析产出）、修订号（服务端自增）——
 * 本命令里没有那些字段。
 *
 * @param name           流水线名（仓库内唯一）
 * @param repositoryId   归属仓库
 * @param yamlText       YAML 原文（三层防护全过才落库）
 * @param triggers       触发配置（至少一种；cron 全量校验在服务层）
 * @param runnerServerId 执行目标（= M10 服务器；服务层校验归属）
 * @param confirmed      二次确认（高危——428）
 */
public record CreatePipelineCommand(
        String name,
        Long repositoryId,
        String yamlText,
        TriggersSpec triggers,
        Long runnerServerId,
        Boolean confirmed,
        Long projectId) {

    public CreatePipelineCommand(
            String name,
            Long repositoryId,
            String yamlText,
            TriggersSpec triggers,
            Long runnerServerId,
            Boolean confirmed) {
        this(name, repositoryId, yamlText, triggers, runnerServerId, confirmed, null);
    }
}
