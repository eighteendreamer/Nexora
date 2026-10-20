package com.nexora.report.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.report.domain.model.Dashboard;
import java.time.Instant;
import java.util.Optional;

/** 看板仓储（{@code data.dashboard}）。 */
public interface DashboardStore {

    /**
     * 插入。
     *
     * @param dashboard 聚合
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 重名（409）
     */
    Dashboard insert(Dashboard dashboard);

    /**
     * 按标识查（租户内，未删除）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Dashboard> findById(long tenantId, long id);

    /**
     * 分页。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 一页
     */
    PageSlice<Dashboard> search(long tenantId, int offset, int limit);

    /**
     * 乐观锁更新。
     *
     * @param dashboard 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Dashboard> updateWithVersion(Dashboard dashboard);

    /**
     * 软删（条件更新）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      时间
     * @return {@code true} 表示本次真的改了 1 行
     */
    boolean markDeleted(long tenantId, long id, Instant now);
}
