package com.nexora.cicd.application.command;

/**
 * 秘密写入的命令（{@code 04} §2.5 端点 22 —— 新建 / 轮换，**write-only**）。
 *
 * <p>⚠️ 值只在本命令的生命周期内存在：服务层加密后即丢（库里只有密文）；
 * 与变量的同键冲突（{@code CI_SECRET_KEY_CONFLICT}）由服务层跨两表校验。
 *
 * @param key        键名
 * @param pipelineId 作用域（{@code null} = 租户级）
 * @param value      明文值（拒换行/NUL、≤4KB）
 * @param confirmed  二次确认（**秘密写要确认**——{@code 04} §一 的 11 处之一）
 */
public record SaveSecretCommand(String key, Long pipelineId, String value, Boolean confirmed) {
}
