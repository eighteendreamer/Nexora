package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.UsageRecord;
import java.time.Instant;
import java.util.List;

/**
 * 用量仓储（{@code platform.billing_usage_record}，append-only）。
 *
 * <h2>⚠️ 没有 {@code update} / {@code delete}</h2>
 * <p>用量是<b>事实</b>：发生了就是发生了。补报走「再记一条」，不是改历史
 * （{@code 02} §7.1）。→ 接口上<b>不提供</b>那两个方法，比提供后再约束更可靠
 * （{@code MEMORY.md} 1.8④：形状保证）。
 */
public interface UsageRecordStore {

    /**
     * 追加一条。
     *
     * @param record 记录
     * @return 带标识的记录（{@code id} 由库生成 —— {@code MEMORY.md} 2.9）
     */
    UsageRecord insert(UsageRecord record);

    /**
     * 某租户某指标的用量（按发生时间倒序）。
     *
     * @param tenantId 租户
     * @param metric   指标（可空 = 全部指标）
     * @param from     起始（含）
     * @param to       截止（不含）
     * @param limit    最多返回条数
     * @return 列表
     */
    List<UsageRecord> findRecent(long tenantId, String metric, Instant from, Instant to, int limit);
}
