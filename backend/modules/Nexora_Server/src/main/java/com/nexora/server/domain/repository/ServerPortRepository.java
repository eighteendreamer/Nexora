package com.nexora.server.domain.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 服务器监听端口仓储（<strong>观测数据，整组替换</strong>）。
 *
 * <p>⚠️ 本仓储<strong>不返回领域对象</strong>，只返回 {@code PortView} ——
 * 端口是<strong>观测结果</strong>，它没有业务行为（不是聚合）。
 * 与 M09 的 {@code TestCaseStep} 同一取舍：**没有行为的观测数据用读模型表达**。
 */
public interface ServerPortRepository {

    /**
     * 查某服务器的端口。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @return 端口列表
     */
    List<PortView> findByServerId(long tenantId, long serverId);

    /**
     * 批量查多台服务器的端口（<strong>避免 N+1</strong>）。
     *
     * @param tenantId  租户标识
     * @param serverIds 服务器标识集合
     * @return 服务器标识 → 端口列表
     */
    Map<Long, List<PortView>> findByServerIds(long tenantId, Collection<Long> serverIds);

    /**
     * 整组替换某服务器的端口。
     *
     * <p>⚠️ <strong>先删后插，同一事务</strong> ——
     * 「先插后删」会在 {@code uk_server_port} 上撞重复键。
     *
     * @param tenantId 租户标识
     * @param serverId 服务器标识
     * @param ports    目标端口（空表示清空）
     */
    void replaceForServer(long tenantId, long serverId, Collection<PortView> ports);

    /**
     * 端口读模型。
     *
     * @param port        端口号
     * @param protocol    协议（{@code tcp} / {@code udp}）
     * @param bindAddress 绑定地址，可为 {@code null}
     * @param processName 进程名，可为 {@code null}
     */
    record PortView(int port, String protocol, String bindAddress, String processName) {
    }
}
