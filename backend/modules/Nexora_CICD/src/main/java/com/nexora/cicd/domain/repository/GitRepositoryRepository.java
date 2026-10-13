package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.GitRepository;
import com.nexora.cicd.domain.model.RepositoryName;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 仓库仓储（{@code 02-domain-model.md} §2；{@code 03} 表一）。
 *
 * <p>⚠️ 纪律（照 M17 的仓储）：
 * <ul>
 *   <li>唯一约束的翻译在**实现层**（服务层的预检查是「可读的 409」，实现层的
 *       {@code DuplicateKeyException} 翻译是**竞态兜底**）；</li>
 *   <li><strong>版本递增只在实现层一处</strong>（新版本 = 期望版本 + 1）；</li>
 *   <li>所有按租户的查询都带 {@code tenant_id} + {@code deleted_at IS NULL}。</li>
 * </ul>
 */
public interface GitRepositoryRepository {

    /**
     * 插入并返回带主键的对象。
     *
     * @param repository 新仓库
     * @return 落库后的仓库
     */
    GitRepository insert(GitRepository repository);

    /**
     * 按主键查询（租户内、未软删）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 仓库
     */
    Optional<GitRepository> findById(long tenantId, long id);

    /**
     * 按名称查询（租户内、未软删——重名预检查）。
     *
     * @param tenantId 租户
     * @param name     名称
     * @return 仓库
     */
    Optional<GitRepository> findByName(long tenantId, RepositoryName name);

    /**
     * 按 token 哈希查询 —— **webhook 入口路由**（无会话路径：token 定位仓库）。
     *
     * <p>⚠️ **不按租户**：token 全局唯一（{@code uk_ci_repository_token}），
     * 外部请求里没有租户上下文——仓库自带 {@code tenantId}。
     *
     * @param tokenHash SHA-256 hex（{@code WebhookToken.sha256Hex} 的产物）
     * @return 仓库
     */
    Optional<GitRepository> findByTokenHash(String tokenHash);

    /**
     * 批量按标识查（避免 N+1——列表页补 repositoryName）。
     *
     * @param tenantId 租户
     * @param ids      标识集合（空集合直接返回空列表）
     * @return 列表（缺失的标识被忽略）
     */
    List<GitRepository> findByIds(long tenantId, java.util.Collection<Long> ids);

    /**
     * 分页（租户内、未软删、id 升序）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表
     */
    List<GitRepository> findPage(long tenantId, int offset, int limit);

    /**
     * 计数（租户内、未软删）。
     *
     * @param tenantId 租户
     * @return 总数
     */
    long count(long tenantId);

    /**
     * 乐观锁更新（版本递增在实现层一处；0 行 = 版本冲突或已删）。
     *
     * @param repository 聚合（须带 id 与期望版本）
     * @return 更新后的聚合（0 行 = 空）
     */
    Optional<GitRepository> updateWithVersion(GitRepository repository);

    /**
     * 软删（条件：版本匹配 + 未删；部分更新——{@code ignoreNulls=true}）。
     *
     * @param tenantId        租户
     * @param id              标识
     * @param expectedVersion 期望版本
     * @param at              删除时间
     * @param operator        操作者
     * @return 是否命中
     */
    boolean softDelete(long tenantId, long id, long expectedVersion, Instant at, String operator);
}
