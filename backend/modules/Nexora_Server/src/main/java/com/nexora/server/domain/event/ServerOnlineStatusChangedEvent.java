package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 服务器在线状态翻转事件（<strong>本模块最需要注意的一个事件</strong>）。
 *
 * <p>预期订阅方：M20 Notification（离线告警）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.1）。
 *
 * <h2>⚠️ 只在<u>翻转</u>时发，不是每次心跳</h2>
 * <p>60s 心跳 × 100 台服务器 = <strong>144,000 个事件/天</strong>，
 * 而其中绝大多数是「还是 ONLINE」。<strong>那是无效唤醒。</strong>
 *
 * <p>判据：<em>「状态事件」的语义是「状态变了」，不是「我检查过了」。</em>
 *
 * <h2>⚠️ {@code fromStatus} / {@code toStatus} 用 {@code String} 不用枚举</h2>
 * <p>订阅方不会因为本模块加了一个状态取值而<strong>编译失败</strong>，
 * 但<strong>必须处理未知值</strong>（{@code package-info} 的载荷禁令）。
 *
 * @param tenantId   租户标识
 * @param serverId   服务器标识
 * @param name       服务器名称
 * @param fromStatus 原状态
 * @param toStatus   新状态
 * @param occurredAt 发生时间
 */
public record ServerOnlineStatusChangedEvent(
        long tenantId,
        long serverId,
        String name,
        String fromStatus,
        String toStatus,
        Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId   租户标识
     * @param serverId   服务器标识
     * @param name       名称
     * @param fromStatus 原状态
     * @param toStatus   新状态
     * @param occurredAt 发生时间
     */
    public ServerOnlineStatusChangedEvent {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(fromStatus, "fromStatus");
        Objects.requireNonNull(toStatus, "toStatus");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId   租户标识
     * @param serverId   服务器标识
     * @param name       名称
     * @param fromStatus 原状态
     * @param toStatus   新状态
     * @return 事件
     */
    public static ServerOnlineStatusChangedEvent of(
            long tenantId, long serverId, String name, String fromStatus, String toStatus) {
        return new ServerOnlineStatusChangedEvent(
                tenantId, serverId, name, fromStatus, toStatus, Instant.now());
    }

    /**
     * 是否变为离线（供订阅方快速判断是否要告警）。
     *
     * @return {@code true} 表示新状态是 OFFLINE
     */
    public boolean becameOffline() {
        return "OFFLINE".equals(toStatus);
    }
}
