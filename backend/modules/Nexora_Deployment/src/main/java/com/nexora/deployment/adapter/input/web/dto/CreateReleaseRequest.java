package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.command.CreateReleaseCommand;

/**
 * 发起发布请求体（{@code 04} §3.1）。
 *
 * <p>⚠️ <strong>没有 `kind` 字段</strong>：回滚类发布只能走端点 #17
 * （它需要「回滚哪一条」这个上下文）。
 *
 * @param targetId     部署目标
 * @param versionLabel 版本号
 * @param artifactRef  制品引用（可空 —— M16 未交付，只记录不解析）
 * @param confirmed    二次确认
 */
public record CreateReleaseRequest(
        Long targetId, String versionLabel, String artifactRef, Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public CreateReleaseCommand toCommand() {
        return new CreateReleaseCommand(targetId, versionLabel, artifactRef, confirmed);
    }
}
