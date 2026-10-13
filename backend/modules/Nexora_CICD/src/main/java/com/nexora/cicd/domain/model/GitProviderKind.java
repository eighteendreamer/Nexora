package com.nexora.cicd.domain.model;

/**
 * Git 提供商（{@code 02-domain-model.md} §2.1）。
 *
 * <p>它决定 **webhook 载荷的解析分支**（{@code 04} §3.4 的「事件头选哪个」）：
 * {@code GITEA → X-Gitea-Event} / {@code GITLAB → X-Gitlab-Event} /
 * {@code GITHUB → X-GitHub-Event}。
 *
 * <p>库层同源：{@code ck_ci_repository_kind}。⚠️ **不可变**（换 provider = 新建仓库——
 * {@code 04} 端点 3 的行为表里没有改它）。
 */
public enum GitProviderKind {

    /** Gitea / Forgejo 系。 */
    GITEA,

    /** GitLab 系。 */
    GITLAB,

    /** GitHub 系。 */
    GITHUB
}
