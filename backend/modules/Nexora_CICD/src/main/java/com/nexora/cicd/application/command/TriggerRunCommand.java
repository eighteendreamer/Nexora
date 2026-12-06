package com.nexora.cicd.application.command;

import java.util.Map;

/**
 * 手动触发运行的命令（{@code 04} §3.2 端点 11）。
 *
 * <p>⚠️ 前端<strong>永不</strong>传：runnerServerId / revisionNo / 任何「已校验」标记——
 * 本命令里没有那些字段（只传 pipelineId + 变量覆盖值）。
 *
 * @param pipelineId        流水线
 * @param variablesOverride 本次注入覆盖（**只影响本次**——不落库、不进审计的值）
 * @param confirmed         二次确认（高危——428）
 */
public record TriggerRunCommand(
        Long pipelineId,
        Map<String, String> variablesOverride,
        Boolean confirmed,
        String gitBranch,
        String commitSha) {

    /** 兼容旧签名的三参构造（不指定分支/提交时默认走仓库默认分支）。 */
    public TriggerRunCommand(Long pipelineId, Map<String, String> variablesOverride, Boolean confirmed) {
        this(pipelineId, variablesOverride, confirmed, null, null);
    }
}
