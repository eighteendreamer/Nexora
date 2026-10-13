package com.nexora.cicd.adapter.input.web.dto;

import com.nexora.cicd.application.RepositoryView;
import java.time.Instant;

/**
 * 仓库响应（{@code 04} §2.1 端点 1/3 的行形状）。
 *
 * <p>⚠️ **没有 token 的任何形态**（列表/详情/修改的响应里都不存在该字段——
 * 形状即防线；token 只在创建与轮换的响应里出现一次）。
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
 */
public record RepositoryResponse(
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
     * 由视图转换。
     *
     * @param view 视图
     * @return 响应
     */
    public static RepositoryResponse from(RepositoryView view) {
        return new RepositoryResponse(
                view.id(),
                view.name(),
                view.providerKind(),
                view.repoUrl(),
                view.defaultBranch(),
                view.checkoutSecretKey(),
                view.enabled(),
                view.version(),
                view.createdAt(),
                view.updatedAt());
    }
}
