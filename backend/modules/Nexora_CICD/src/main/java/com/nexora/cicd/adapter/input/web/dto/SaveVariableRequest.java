package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.SaveVariableCommand;

/**
 * 变量写入请求体（{@code 04} §2.5 端点 19 —— upsert）。
 *
 * @param key        键名
 * @param pipelineId 作用域（可空 = 租户级）
 * @param value      值（明文）
 */
public record SaveVariableRequest(String key, Long pipelineId, String value) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public SaveVariableCommand toCommand() {
        return new SaveVariableCommand(key, pipelineId, value);
    }
}
