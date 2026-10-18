package com.nexora.deployment.application.command;

/**
 * 发起发布的命令（{@code 04} §3.1）。
 *
 * <p>⚠️ <strong>没有 `kind` 字段</strong>：回滚类发布只能走端点 #17
 * （它需要「回滚哪一条」这个上下文，而这个上下文只有原发布能提供）。
 * 让客户端自己填 `kind=ROLLBACK` 会让「回滚目标」变成一个可选字段 ——
 * 而它是审计的关键（{@code 04} §五 的同一判据）。
 *
 * @param targetId    部署目标
 * @param versionLabel 版本号
 * @param artifactRef  制品引用（可空 —— M16 未交付，只记录不解析）
 * @param confirmed    二次确认（缺 → 428）
 */
public record CreateReleaseCommand(
        Long targetId, String versionLabel, String artifactRef, Boolean confirmed) {
}
