package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 服务器登记事件。
 *
 * <p>预期订阅方：M12 Monitor（开始采集）、M13 Log（开始采集）。
 * <strong>当前无订阅方</strong>（{@code 06-event-contract.md} §3.1）。
 *
 * <p>依据 {@code 06-event-contract.md} §3。
 *
 * @param tenantId   租户标识
 * @param serverId   服务器标识
 * @param name       服务器名称
 * @param host       地址
 * @param port       SSH 端口
 * @param environment 环境（{@code String}，见 {@code package-info} 的载荷禁令）
 * @param occurredAt 发生时间
 */
public record ServerRegisteredEvent(
        long tenantId,
        long serverId,
        String name,
        String host,
        int port,
        String environment,
        Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * <p>⚠️ <strong>不做业务校验</strong>：事件是<strong>已发生事实的记录</strong>，
     * 对它做校验等于「事后否认事实」。校验发生在聚合里。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param name        名称
     * @param host        地址
     * @param port        端口
     * @param environment 环境
     * @param occurredAt  发生时间
     */
    public ServerRegisteredEvent {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId    租户标识
     * @param serverId    服务器标识
     * @param name        名称
     * @param host        地址
     * @param port        端口
     * @param environment 环境
     * @return 事件
     */
    public static ServerRegisteredEvent of(
            long tenantId, long serverId, String name, String host, int port, String environment) {
        return new ServerRegisteredEvent(
                tenantId, serverId, name, host, port, environment, Instant.now());
    }
}
