package com.nexora.ai.domain.repository;

import com.nexora.ai.domain.model.SqlProposal;
import java.util.List;
import java.util.Optional;

/** SQL 提案仓储（{@code platform.ai_sql_proposal}）。 */
public interface SqlProposalStore {

    /**
     * 插入。
     *
     * @param proposal 聚合
     * @return 带标识的聚合
     */
    SqlProposal insert(SqlProposal proposal);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 提案
     */
    Optional<SqlProposal> findById(long tenantId, long id);

    /**
     * 分页（租户内，按时间倒序）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表
     */
    List<SqlProposal> findPage(long tenantId, int offset, int limit);

    /**
     * 计数。
     *
     * @param tenantId 租户
     * @return 总数
     */
    long count(long tenantId);

    /**
     * 乐观锁更新（状态推进用它 —— 不是先查再写）。
     *
     * @param proposal 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<SqlProposal> updateWithVersion(SqlProposal proposal);
}
