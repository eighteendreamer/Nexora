package com.nexora.billing.domain.repository;

import com.nexora.billing.domain.model.Invoice;
import com.nexora.billing.domain.model.InvoiceStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** 账单仓储（{@code platform.billing_invoice}）。 */
public interface InvoiceStore {

    /**
     * 插入（⚠️ 同订阅同周期重复 → {@code DuplicateKeyException} 由应用层转成「返回已有那张」）。
     *
     * @param invoice 聚合
     * @return 带标识的聚合
     */
    Invoice insert(Invoice invoice);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 聚合
     */
    Optional<Invoice> findById(long tenantId, long id);

    /**
     * 按「订阅 + 账期开始」查（出账幂等的读侧 —— {@code 01} D2108）。
     *
     * @param tenantId       租户
     * @param subscriptionId 订阅
     * @param periodStart    账期开始
     * @return 已有账单
     */
    Optional<Invoice> findByPeriod(long tenantId, long subscriptionId, Instant periodStart);

    /**
     * 账单列表（可选按状态过滤）。
     *
     * @param tenantId 租户
     * @param status   账单状态（可空 = 全部）
     * @param offset   偏移
     * @param limit    条数
     * @return 列表（创建时间倒序）
     */
    List<Invoice> findPage(long tenantId, InvoiceStatus status, int offset, int limit);

    /**
     * 账单列表（全部状态）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表（创建时间倒序）
     */
    default List<Invoice> findPage(long tenantId, int offset, int limit) {
        return findPage(tenantId, null, offset, limit);
    }

    /**
     * 条数（可选按状态过滤）。
     *
     * @param tenantId 租户
     * @param status   账单状态（可空 = 全部）
     * @return 条数
     */
    long count(long tenantId, InvoiceStatus status);

    /**
     * 条数（全部状态）。
     *
     * @param tenantId 租户
     * @return 条数
     */
    default long count(long tenantId) {
        return count(tenantId, null);
    }

    /**
     * 乐观锁更新。
     *
     * @param invoice 聚合
     * @return 更新后的聚合；版本不匹配 → 空
     */
    Optional<Invoice> updateWithVersion(Invoice invoice);
}
