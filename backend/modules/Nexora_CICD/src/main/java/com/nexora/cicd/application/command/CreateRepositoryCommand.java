package com.nexora.cicd.application.command;

import com.nexora.cicd.domain.model.GitProviderKind;

/**
 * 新建仓库的命令（{@code 04} §2.1 端点 2）。
 *
 * <p>⚠️ 前端<strong>永不</strong>传 token（服务端签发——签发三段式）；本命令里没有它。
 *
 * @param name             仓库名（租户内唯一）
 * @param providerKind     提供商（GITEA / GITLAB / GITHUB；创建后不可改）
 * @param repoUrl          地址（只接受 https://）
 * @param defaultBranch    默认分支（空 = 服务端取 {@code main}）
 * @param checkoutSecretKey checkout 密钥**键名**引用（可空；创建后不可改）
 * @param confirmed        二次确认（高危——缺省由服务层判 428，不是 400）
 */
public record CreateRepositoryCommand(
        String name,
        GitProviderKind providerKind,
        String repoUrl,
        String defaultBranch,
        String checkoutSecretKey,
        Boolean confirmed) {
}
