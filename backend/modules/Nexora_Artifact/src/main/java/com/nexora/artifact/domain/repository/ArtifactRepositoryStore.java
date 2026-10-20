package com.nexora.artifact.domain.repository;

import com.nexora.artifact.domain.model.ArtifactRepository;
import java.util.List;
import java.util.Optional;

/**
 * 制品仓库仓储（{@code devops.artifact_repository}）。
 *
 * <h2>⚠️ 命名：为什么是 {@code Store} 而不是 {@code <聚合>Repository}</h2>
 * <p>本模块的聚合<b>本身就叫</b> {@link ArtifactRepository}（制品仓库）。
 * 若照平台惯例把它写成 {@code ArtifactRepositoryRepository}，读代码的人会在
 * {@code artifactRepositoryRepository.findById(...)} 前停一下；而若写成
 * {@code ArtifactRepository}，它会与聚合<b>同名</b>（同包不同包都允许，但任何同时用到两者的
 * 文件都得写全限定名）。两个接口统一用 {@code Store} 后缀回避这个撞名
 * （先例：M06 的 {@code AuditArchiveStore}）。
 *
 * <h2>⚠️ 没有 {@code delete}</h2>
 * <p>仓库不可删、只停用（{@code 02} §2.2 不变式 4 —— 有制品引用；
 * {@code MEMORY.md} 4.14：有历史引用的实体不删）。
 */
public interface ArtifactRepositoryStore {

    /**
     * 插入。
     *
     * @param repository 聚合（{@code id} 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 租户内重名（409）
     */
    ArtifactRepository insert(ArtifactRepository repository);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合（不存在 / 跨租户 → 空）
     */
    Optional<ArtifactRepository> findById(long tenantId, long id);

    /**
     * 按名称查（租户内 —— 重名判定的读侧）。
     *
     * @param tenantId 租户
     * @param name     名称（调用方已 trim）
     * @return 聚合
     */
    Optional<ArtifactRepository> findByName(long tenantId, String name);

    /**
     * 全部仓库（<b>不分页</b> —— 个位数，{@code 04} §一 的例外）。
     *
     * @param tenantId 租户
     * @return 按名称排序
     */
    List<ArtifactRepository> findAll(long tenantId);

    /**
     * 乐观锁更新。
     *
     * @param repository 聚合（{@code version} = 期望旧版本）
     * @return 更新后的聚合；版本不匹配 / 不存在 → 空
     * @throws com.nexora.core.common.exception.NexoraException 改名撞重名（409）
     */
    Optional<ArtifactRepository> updateWithVersion(ArtifactRepository repository);
}
