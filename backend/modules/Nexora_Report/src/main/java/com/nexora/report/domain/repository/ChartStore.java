package com.nexora.report.domain.repository;

import com.nexora.core.common.pagination.PageSlice;
import com.nexora.report.domain.model.Chart;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 图表仓储（{@code data.chart}）。 */
public interface ChartStore {

    /**
     * 插入。
     *
     * @param chart 聚合（{@code id} 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 重名（409）
     */
    Chart insert(Chart chart);

    /**
     * 按标识查（租户内，未删除）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Chart> findById(long tenantId, long id);

    /**
     * 分页。
     *
     * @param tenantId  租户
     * @param datasetId 数据集（可空）
     * @param offset    偏移
     * @param limit     条数
     * @return 一页
     */
    PageSlice<Chart> search(long tenantId, Long datasetId, int offset, int limit);

    /**
     * 乐观锁更新。
     *
     * @param chart 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Chart> updateWithVersion(Chart chart);

    /**
     * 软删（条件更新）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      时间
     * @return {@code true} 表示本次真的改了 1 行
     */
    boolean markDeleted(long tenantId, long id, Instant now);

    /**
     * 某个数据集被多少个（未删除的）图表引用。
     *
     * @param tenantId  租户
     * @param datasetId 数据集
     * @return 个数
     */
    long countByDataset(long tenantId, long datasetId);

    /**
     * 按标识批量查（看板渲染用 —— ⚠️ 只看未删除的）。
     *
     * @param tenantId 租户
     * @param ids      标识集合
     * @return 找到的图表
     */
    List<Chart> findByIds(long tenantId, java.util.Collection<Long> ids);
}
