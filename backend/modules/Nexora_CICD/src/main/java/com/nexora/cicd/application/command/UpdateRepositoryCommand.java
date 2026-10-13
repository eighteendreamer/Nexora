package com.nexora.cicd.application.command;

/**
 * 修改仓库的命令（{@code 04} §2.1 端点 3 —— PATCH 语义：{@code null} = 不改）。
 *
 * <p>⚠️ 可改面 = **改名 / 分支 / 启停**（{@code 04} 端点 3 逐字）——
 * provider / URL / checkoutSecretKey **不可改**（本命令里没有那些字段）。
 *
 * @param name          新名称（{@code null} = 不改）
 * @param defaultBranch 新分支（{@code null} = 不改）
 * @param enabled       启停（{@code null} = 不改）
 * @param version       期望版本（乐观锁——必填）
 * @param confirmed     二次确认（高危——428）
 */
public record UpdateRepositoryCommand(
        String name,
        String defaultBranch,
        Boolean enabled,
        Long version,
        Boolean confirmed) {
}
