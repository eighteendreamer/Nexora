package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.Subscription;
import java.util.List;
import java.util.Optional;

/**
 * 订阅仓储（{@code platform.billing_subscription}）。
 *
 * <h2>⚠️⚠️ 「一个租户至多一个活跃订阅」由<b>库层部分唯一索引</b>保证</h2>
 * <p>本接口的 {@link #insert} 把 {@code DuplicateKeyException} 翻译成
 * 409 {@code SUBSCRIPTION_EXISTS} —— 应用层**不做**「先查再插」（那是两个事务之间的竞态）。
 */
public interface SubscriptionStore {

    /**
     * 插入。
     *
     * @param subscription 聚合（{@code id} 空）
     * @return 带数据库生成标识的聚合
     * @throws com.nexora.core.common.exception.NexoraException 已有活跃订阅（409）
     */
    Subscription insert(Subscription subscription);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Subscription> findById(long tenantId, long id);

    /**
     * 当前活跃订阅（`TRIALING` / `ACTIVE` / `PAST_DUE`）。
     *
     * @param tenantId 租户
     * @return 聚合（没有 → 空 —— ⚠️ 「没有订阅」是正常状态，不是错误）
     */
    Optional<Subscription> findActiveByTenant(long tenantId);

    /**
     * 订阅历史（含已取消 / 已到期）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表（按创建时间倒序）
     */
    List<Subscription> findHistory(long tenantId, int offset, int limit);

    /**
     * 历史条数。
     *
     * @param tenantId 租户
     * @return 条数
     */
    long countHistory(long tenantId);

    /**
     * 乐观锁更新。
     *
     * @param subscription 聚合（{@code version} = 期望旧版本）
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Subscription> updateWithVersion(Subscription subscription);
}
