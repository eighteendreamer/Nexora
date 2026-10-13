package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.command.UpdateRepositoryCommand;

/**
 * 修改仓库的请求体（{@code 04} §2.1 端点 3 —— PATCH 语义：{@code null} = 不改）。
 *
 * <p>⚠️ 可改面 = 改名 / 分支 / 启停（provider / URL / checkoutSecretKey 不在本形状里）。
 *
 * @param name          新名称（可空）
 * @param defaultBranch 新分支（可空）
 * @param enabled       启停（可空）
 * @param version       期望版本（乐观锁）
 * @param confirmed     二次确认
 */
public record UpdateRepositoryRequest(
        String name, String defaultBranch, Boolean enabled, Long version, Boolean confirmed) {

    /**
     * 转命令。
     *
     * @return 命令
     */
    public UpdateRepositoryCommand toCommand() {
        return new UpdateRepositoryCommand(name, defaultBranch, enabled, version, confirmed);
    }
}
