package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.RepositoryView;
import java.time.Instant;

/**
 * 仓库创建响应（{@code 04} §3.1 —— **webhookToken 全生命周期只出现这一次**）。
 *
 * <p>⚠️ {@code webhookUrl} 是**相对路径**（后端不猜部署域名——前端拼
 * {@code window.location.origin}）；{@code webhookToken} 是明文（库里只有哈希）。
 *
 * @param id                标识
 * @param name              名称
 * @param providerKind      提供商
 * @param repoUrl           地址
 * @param defaultBranch     默认分支
 * @param checkoutSecretKey checkout 密钥键名（可空）
 * @param enabled           启用态
 * @param version           乐观锁版本
 * @param createdAt         创建时间
 * @param updatedAt         更新时间
 * @param webhookToken      **明文 token**（只回显一次）
 * @param webhookUrl        webhook 相对路径（provider + token）
 */
public record RepositoryCreatedResponse(
        long id,
        String name,
        String providerKind,
        String repoUrl,
        String defaultBranch,
        String checkoutSecretKey,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt,
        String webhookToken,
        String webhookUrl) {

    /**
     * 由视图 + 明文 token 转换。
     *
     * @param view         视图
     * @param webhookToken 明文 token（只回显一次）
     * @return 响应
     */
    public static RepositoryCreatedResponse from(RepositoryView view, String webhookToken) {
        return new RepositoryCreatedResponse(
                view.id(),
                view.name(),
                view.providerKind(),
                view.repoUrl(),
                view.defaultBranch(),
                view.checkoutSecretKey(),
                view.enabled(),
                view.version(),
                view.createdAt(),
                view.updatedAt(),
                webhookToken,
                webhookPath(view.providerKind(), webhookToken));
    }

    /**
     * webhook 相对路径（{@code 04} §3.1）。
     *
     * @param providerKind 提供商
     * @param webhookToken 明文 token
     * @return 相对路径（前端拼 origin）
     */
    public static String webhookPath(String providerKind, String webhookToken) {
        return "/api/v1/ci/webhooks/" + providerKind.toLowerCase(java.util.Locale.ROOT) + "/" + webhookToken;
    }
}
