package com.nexora.database.domain.repository;

import com.nexora.database.domain.model.QueryHistoryEntry;
import com.nexora.database.domain.model.QueryHistoryStatus;
import java.time.Instant;
import java.util.List;

/**
 * 查询历史仓储（**append-only**，{@code 02} §5.3）。
 *
 * <p>⚠️⚠️ 本接口**刻意不存在** update / delete-by-id 方法 —— 历史是日志式记录，
 * 「改历史」没有任何合法场景。`09` 的架构测试断言这一点（照 M05 的
 * 「仓储不得有 update/delete 方法」先例）。
 *
 * <p>唯一的删除路径是 {@link #deleteBefore}（Housekeeping 的保留期时间界——
 * 它按租户执行，因为保留期是**租户级配置**，{@code DatabaseSettings} 读）。
 */
public interface QueryHistoryRepository {

    /**
     * 追加一条（回填主键）。
     *
     * @param entry 历史条目（未持久化）
     * @return 带标识的条目
     */
    QueryHistoryEntry append(QueryHistoryEntry entry);

    /**
     * 分页列表（按 {@code created_at} 降序；过滤条件全可空 = 不过滤）。
     *
     * @param tenantId     租户
     * @param connectionId 连接过滤（可空）
     * @param status       状态过滤（可空）
     * @param from         时间下界（含，可空）
     * @param to           时间上界（含，可空）
     * @param offset       偏移
     * @param limit        条数
     * @return 列表
     */
    List<QueryHistoryEntry> findPage(
            long tenantId,
            Long connectionId,
            QueryHistoryStatus status,
            Instant from,
            Instant to,
            int offset,
            int limit);

    /**
     * 计数（与 {@link #findPage} 同口径）。
     *
     * @param tenantId     租户
     * @param connectionId 连接过滤（可空）
     * @param status       状态过滤（可空）
     * @param from         时间下界（含，可空）
     * @param to           时间上界（含，可空）
     * @return 总数
     */
    long count(
            long tenantId,
            Long connectionId,
            QueryHistoryStatus status,
            Instant from,
            Instant to);

    /**
     * 删除某租户 {@code created_at < cutoff} 的历史（**仅 Housekeeping 调用**）。
     *
     * @param tenantId 租户
     * @param cutoff   截止时间（严格小于才删——「恰好等于」不算过期）
     * @return 删除行数
     */
    int deleteBefore(long tenantId, Instant cutoff);

    /**
     * 有历史记录的租户清单（Housekeeping 用来逐租户套用各自的保留期——
     * 保留期是租户级配置，不能用平台默认一刀切）。
     *
     * @return 租户标识列表
     */
    List<Long> findDistinctTenantIds();
}
