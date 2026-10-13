package com.nexora.cicd.application;

import com.nexora.cicd.domain.model.GitRepository;
import java.time.Instant;

/**
 * 仓库读模型（{@code 04} §2.1 的行形状）。
 *
 * <p>⚠️ **没有 token 的任何形态**（哈希也不回——列表页用不到它；形状即防线）。
 *
 * @param id                标识
 * @param name              名称
 * @param providerKind      提供商
 * @param repoUrl           地址
 * @param defaultBranch     默认分支
 * @param checkoutSecretKey checkout 密钥键名（可空）
 * @param enabled           启用态
 * @param version           乐观锁版本（行级动作要用）
 * @param createdAt         创建时间
 * @param updatedAt         更新时间
 */
public record RepositoryView(
        long id,
        String name,
        String providerKind,
        String repoUrl,
        String defaultBranch,
        String checkoutSecretKey,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由聚合转换。
     *
     * @param repository 聚合
     * @return 视图
     */
    public static RepositoryView from(GitRepository repository) {
        return new RepositoryView(
                repository.id(),
                repository.name().value(),
                repository.providerKind().name(),
                repository.repoUrl().value(),
                repository.defaultBranch().value(),
                repository.checkoutSecretKey(),
                repository.enabled(),
                repository.version(),
                repository.createdAt(),
                repository.updatedAt());
    }
}
