package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 服务器删除事件（软删除）。
 *
 * <p>预期订阅方：M12 Monitor（停止采集）、M13 Log（停止采集）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.1）。
 *
 * @param tenantId   租户标识
 * @param serverId   服务器标识
 * @param name       服务器名称
 * @param occurredAt 发生时间
 */
public record ServerDeletedEvent(
        long tenantId, long serverId, String name, Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId   租户标识
     * @param serverId   服务器标识
     * @param name       名称
     * @param occurredAt 发生时间
     */
    public ServerDeletedEvent {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param name     名称
     * @return 事件
     */
    public static ServerDeletedEvent of(long tenantId, long serverId, String name) {
        return new ServerDeletedEvent(tenantId, serverId, name, Instant.now());
    }
}
