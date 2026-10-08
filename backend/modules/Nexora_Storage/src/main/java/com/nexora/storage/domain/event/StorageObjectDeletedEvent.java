package com.nexora.storage.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 对象删除事件（{@code 06-event-contract.md} §3.3）。
 *
 * <p>预期订阅方：无（<strong>建议</strong>留给 M20 Notification）。
 *
 * <h2>⚠️ {@code expired} 区分「有人删了它」与「它到期了」</h2>
 * <p>前者是<strong>用户的动作</strong>（要通知、要审计）；
 * 后者是<strong>平台的维护</strong>（大多数订阅方应当忽略）。
 * <p>⚠️ 没有这个字段，订阅方会对「到期清理」也发通知 ——
 * 而那是<strong>每天几百条</strong>的噪音。
 *
 * <h2>⚠️ 本事件只表示「<u>已标记</u>删除」，不表示「字节已删」</h2>
 * <p>标记与真删是两步（{@code 03-database-design} §7.2）：
 * 先标记（可审计、可回滚），再由独立动作真删。
 * <strong>合并成一步会让误删无法恢复。</strong>
 *
 * @param tenantId  租户标识
 * @param key       对象键
 * @param expired   是否因<strong>到期</strong>而删（{@code false} 表示有人显式删除）
 * @param deletedAt 删除时刻
 */
public record StorageObjectDeletedEvent(
        long tenantId,
        String key,
        boolean expired,
        Instant deletedAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId  租户标识
     * @param key       对象键
     * @param expired   是否到期删除
     * @param deletedAt 删除时刻
     */
    public StorageObjectDeletedEvent {
        Objects.requireNonNull(key, "对象键不可为空");
        Objects.requireNonNull(deletedAt, "删除时刻不可为空");
    }

    /**
     * 构造事件。
     *
     * @param tenantId  租户标识
     * @param key       对象键
     * @param expired   是否到期删除
     * @param deletedAt 删除时刻
     * @return 事件
     */
    public static StorageObjectDeletedEvent of(long tenantId, String key, boolean expired, Instant deletedAt) {
        return new StorageObjectDeletedEvent(tenantId, key, expired, deletedAt);
    }
}
