package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.SaveSecretCommand;

/**
 * 秘密写入请求体（{@code 04} §2.5 端点 22 —— 新建 / 轮换，**write-only**）。
 *
 * <p>⚠️ {@code confirmed} **不加** {@code @NotNull}（缺省应得 428 而不是 400）。
 *
 * @param key        键名
 * @param pipelineId 作用域（可空 = 租户级）
 * @param value      明文值（加密后即丢——库里只有密文）
 * @param confirmed  二次确认
 */
public record SaveSecretRequest(String key, Long pipelineId, String value, Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public SaveSecretCommand toCommand() {
        return new SaveSecretCommand(key, pipelineId, value, confirmed);
    }
}
