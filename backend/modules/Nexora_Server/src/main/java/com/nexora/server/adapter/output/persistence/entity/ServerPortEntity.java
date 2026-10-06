package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 服务器监听端口持久化实体，对应 {@code infra.server_port}（{@code V1001}）。
 *
 * <p>⚠️ 库层 {@code uk_server_port} 唯一约束防「整组替换写错成追加」——
 * 没有它的话，同一端口会出现多行，而界面上看起来只是「端口列表变长了」。
 */
@Table(value = "server_port", schema = "infra")
public class ServerPortEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 端口号 */
    private Integer port;

    /** 协议（tcp / udp） */
    private String protocol;

    /** 绑定地址，可为 null */
    private String bindAddress;

    /** 进程名，可为 null */
    private String processName;

    /** 观测时间 */
    private Instant observedAt;

    /**
     * 取标识。
     *
     * @return 标识
     */
    public Long getId() {
        return id;
    }

    /**
     * 设标识。
     *
     * @param id 标识
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public Long getTenantId() {
        return tenantId;
    }

    /**
     * 设租户标识。
     *
     * @param tenantId 租户标识
     */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /**
     * 取服务器标识。
     *
     * @return 服务器标识
     */
    public Long getServerId() {
        return serverId;
    }

    /**
     * 设服务器标识。
     *
     * @param serverId 服务器标识
     */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /**
     * 取端口号。
     *
     * @return 端口号
     */
    public Integer getPort() {
        return port;
    }

    /**
     * 设端口号。
     *
     * @param port 端口号
     */
    public void setPort(Integer port) {
        this.port = port;
    }

    /**
     * 取协议（tcp / udp）。
     *
     * @return 协议（tcp / udp）
     */
    public String getProtocol() {
        return protocol;
    }

    /**
     * 设协议（tcp / udp）。
     *
     * @param protocol 协议（tcp / udp）
     */
    public void setProtocol(String protocol) {
        this.protocol = protocol;
    }

    /**
     * 取绑定地址，可为 null。
     *
     * @return 绑定地址，可为 null
     */
    public String getBindAddress() {
        return bindAddress;
    }

    /**
     * 设绑定地址，可为 null。
     *
     * @param bindAddress 绑定地址，可为 null
     */
    public void setBindAddress(String bindAddress) {
        this.bindAddress = bindAddress;
    }

    /**
     * 取进程名，可为 null。
     *
     * @return 进程名，可为 null
     */
    public String getProcessName() {
        return processName;
    }

    /**
     * 设进程名，可为 null。
     *
     * @param processName 进程名，可为 null
     */
    public void setProcessName(String processName) {
        this.processName = processName;
    }

    /**
     * 取观测时间。
     *
     * @return 观测时间
     */
    public Instant getObservedAt() {
        return observedAt;
    }

    /**
     * 设观测时间。
     *
     * @param observedAt 观测时间
     */
    public void setObservedAt(Instant observedAt) {
        this.observedAt = observedAt;
    }

}
