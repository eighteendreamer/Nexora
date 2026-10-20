package com.nexora.report.domain.repository;

import com.nexora.report.domain.model.Dataset;
import java.util.List;
import java.util.Optional;

/** 数据集仓储（{@code data.dataset}）。 */
public interface DatasetStore {

    /**
     * 插入。
     *
     * @param dataset 聚合（{@code id} 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 重名（409）
     */
    Dataset insert(Dataset dataset);

    /**
     * 按标识查（租户内，未删除）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合（不存在 / 跨租户 / 已软删 → 空）
     */
    Optional<Dataset> findById(long tenantId, long id);

    /**
     * 分页（租户内，未删除）。
     *
     * @param tenantId 租户
     * @param keyword  名字模糊（可空）
     * @param offset   偏移
     * @param limit    条数
     * @return 一页
     */
    com.nexora.core.common.pagination.PageSlice<Dataset> search(
            long tenantId, String keyword, int offset, int limit);

    /**
     * 乐观锁更新。
     *
     * @param dataset 聚合（{@code version} = 期望旧版本）
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Dataset> updateWithVersion(Dataset dataset);

    /**
     * 软删（条件更新：只有未删除的会被改）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @param now      时间
     * @return {@code true} 表示本次真的改了 1 行
     */
    boolean markDeleted(long tenantId, long id, java.time.Instant now);

    /**
     * 全部未删除数据集（供「过期窗口」式的全量装配 —— 这里用于限额与引用检查）。
     *
     * @param tenantId 租户
     * @return 列表
     */
    List<Dataset> findAll(long tenantId);
}
