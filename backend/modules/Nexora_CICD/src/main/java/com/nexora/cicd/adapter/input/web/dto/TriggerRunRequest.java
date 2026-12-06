package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.TriggerRunCommand;
import java.util.Map;

/**
 * 手动触发的请求体（{@code 04} §3.2）。
 *
 * <p>⚠️ 只传变量覆盖 + 确认——runnerServerId / 修订号 / 「已校验」标记都不在形状里。
 *
 * @param variablesOverride 本次注入覆盖（可空——**只影响本次**，不落库、不进审计的值）
 * @param confirmed         二次确认
 */
public record TriggerRunRequest(
        Map<String, String> variablesOverride,
        Boolean confirmed,
        String gitBranch,
        String commitSha) {

    /** 兼容旧签名的两参构造。 */
    public TriggerRunRequest(Map<String, String> variablesOverride, Boolean confirmed) {
        this(variablesOverride, confirmed, null, null);
    }

    /**
     * 转命令。
     *
     * @param pipelineId 路径里的流水线标识
     * @return 命令
     */
    public TriggerRunCommand toCommand(long pipelineId) {
        return new TriggerRunCommand(pipelineId, variablesOverride, confirmed, gitBranch, commitSha);
    }
}
