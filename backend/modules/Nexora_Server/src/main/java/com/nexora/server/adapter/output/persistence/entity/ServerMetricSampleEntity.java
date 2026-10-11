package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 服务器指标样本持久化实体，对应 {@code infra.server_metric_sample}（{@code V1001}）。
 *
 * <p>⚠️ <strong>所有数值字段都是包装类型（可空）</strong> ——
 * 「采集不到」与「值为 0」是两件事（{@code 03-database-design.md} §3.6）。
 * 用原始类型会让 {@code null} 变成 {@code 0}，
 * 而 M12 画出来的曲线会把「没采到」画成「CPU 空闲」。
 *
 * <p>{@code diskJson} / {@code netJson} 是 jsonb 列，必须走
 * {@link com.nexora.core.common.persistence.JsonbStringTypeHandler}。
 */
@Table(value = "server_metric_sample", schema = "infra")
public class ServerMetricSampleEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 采样时间 */
    private Instant sampledAt;

    /** CPU 使用率（%），可为 null */
    private BigDecimal cpuUsagePct;

    /** 1 分钟负载，可为 null */
    private BigDecimal load1;

    /** 5 分钟负载，可为 null */
    private BigDecimal load5;

    /** 15 分钟负载，可为 null */
    private BigDecimal load15;

    /** 内存总量（KB），可为 null */
    private Long memTotalKb;

    /** 可用内存（KB），可为 null */
    private Long memAvailableKb;

    /** 交换区总量（KB），可为 null */
    private Long swapTotalKb;

    /** 可用交换区（KB），可为 null */
    private Long swapFreeKb;

    /** 磁盘（每挂载点一条）的 jsonb */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String diskJson;

    /** 磁盘 <strong>IO 计数</strong>（每设备一条）的 jsonb —— ⚠️ 与 {@code diskJson} 不是一回事 */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String diskIoJson;

    /** 网卡（每网卡一条）的 jsonb */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String netJson;

    /** 运行时长（秒），可为 null */
    private Long uptimeSeconds;

    /** 已建立的 TCP 连接数，可为 null */
    private Integer tcpEstablished;

    /** 运行中的进程数，可为 null */
    private Integer procRunning;

    /** 进程总数，可为 null */
    private Integer procTotal;

    /**
     * 取磁盘 IO（jsonb 字符串）。
     *
     * @return jsonb 字符串，可为 {@code null}
     */
    public String getDiskIoJson() {
        return diskIoJson;
    }

    /**
     * 设磁盘 IO（jsonb 字符串）。
     *
     * @param diskIoJson jsonb 字符串
     */
    public void setDiskIoJson(String diskIoJson) {
        this.diskIoJson = diskIoJson;
    }

    /**
     * 取已建立的 TCP 连接数。
     *
     * @return 连接数，可为 {@code null}
     */
    public Integer getTcpEstablished() {
        return tcpEstablished;
    }

    /**
     * 设已建立的 TCP 连接数。
     *
     * @param tcpEstablished 连接数
     */
    public void setTcpEstablished(Integer tcpEstablished) {
        this.tcpEstablished = tcpEstablished;
    }

    /**
     * 取运行中的进程数。
     *
     * @return 进程数，可为 {@code null}
     */
    public Integer getProcRunning() {
        return procRunning;
    }

    /**
     * 设运行中的进程数。
     *
     * @param procRunning 进程数
     */
    public void setProcRunning(Integer procRunning) {
        this.procRunning = procRunning;
    }

    /**
     * 取进程总数。
     *
     * @return 进程数，可为 {@code null}
     */
    public Integer getProcTotal() {
        return procTotal;
    }

    /**
     * 设进程总数。
     *
     * @param procTotal 进程数
     */
    public void setProcTotal(Integer procTotal) {
        this.procTotal = procTotal;
    }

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
     * 取采样时间。
     *
     * @return 采样时间
     */
    public Instant getSampledAt() {
        return sampledAt;
    }

    /**
     * 设采样时间。
     *
     * @param sampledAt 采样时间
     */
    public void setSampledAt(Instant sampledAt) {
        this.sampledAt = sampledAt;
    }

    /**
     * 取CPU 使用率（%），可为 null。
     *
     * @return CPU 使用率（%），可为 null
     */
    public BigDecimal getCpuUsagePct() {
        return cpuUsagePct;
    }

    /**
     * 设CPU 使用率（%），可为 null。
     *
     * @param cpuUsagePct CPU 使用率（%），可为 null
     */
    public void setCpuUsagePct(BigDecimal cpuUsagePct) {
        this.cpuUsagePct = cpuUsagePct;
    }

    /**
     * 取1 分钟负载，可为 null。
     *
     * @return 1 分钟负载，可为 null
     */
    public BigDecimal getLoad1() {
        return load1;
    }

    /**
     * 设1 分钟负载，可为 null。
     *
     * @param load1 1 分钟负载，可为 null
     */
    public void setLoad1(BigDecimal load1) {
        this.load1 = load1;
    }

    /**
     * 取5 分钟负载，可为 null。
     *
     * @return 5 分钟负载，可为 null
     */
    public BigDecimal getLoad5() {
        return load5;
    }

    /**
     * 设5 分钟负载，可为 null。
     *
     * @param load5 5 分钟负载，可为 null
     */
    public void setLoad5(BigDecimal load5) {
        this.load5 = load5;
    }

    /**
     * 取15 分钟负载，可为 null。
     *
     * @return 15 分钟负载，可为 null
     */
    public BigDecimal getLoad15() {
        return load15;
    }

    /**
     * 设15 分钟负载，可为 null。
     *
     * @param load15 15 分钟负载，可为 null
     */
    public void setLoad15(BigDecimal load15) {
        this.load15 = load15;
    }

    /**
     * 取内存总量（KB），可为 null。
     *
     * @return 内存总量（KB），可为 null
     */
    public Long getMemTotalKb() {
        return memTotalKb;
    }

    /**
     * 设内存总量（KB），可为 null。
     *
     * @param memTotalKb 内存总量（KB），可为 null
     */
    public void setMemTotalKb(Long memTotalKb) {
        this.memTotalKb = memTotalKb;
    }

    /**
     * 取可用内存（KB），可为 null。
     *
     * @return 可用内存（KB），可为 null
     */
    public Long getMemAvailableKb() {
        return memAvailableKb;
    }

    /**
     * 设可用内存（KB），可为 null。
     *
     * @param memAvailableKb 可用内存（KB），可为 null
     */
    public void setMemAvailableKb(Long memAvailableKb) {
        this.memAvailableKb = memAvailableKb;
    }

    /**
     * 取交换区总量（KB），可为 null。
     *
     * @return 交换区总量（KB），可为 null
     */
    public Long getSwapTotalKb() {
        return swapTotalKb;
    }

    /**
     * 设交换区总量（KB），可为 null。
     *
     * @param swapTotalKb 交换区总量（KB），可为 null
     */
    public void setSwapTotalKb(Long swapTotalKb) {
        this.swapTotalKb = swapTotalKb;
    }

    /**
     * 取可用交换区（KB），可为 null。
     *
     * @return 可用交换区（KB），可为 null
     */
    public Long getSwapFreeKb() {
        return swapFreeKb;
    }

    /**
     * 设可用交换区（KB），可为 null。
     *
     * @param swapFreeKb 可用交换区（KB），可为 null
     */
    public void setSwapFreeKb(Long swapFreeKb) {
        this.swapFreeKb = swapFreeKb;
    }

    /**
     * 取磁盘（每挂载点一条）的 jsonb。
     *
     * @return 磁盘（每挂载点一条）的 jsonb
     */
    public String getDiskJson() {
        return diskJson;
    }

    /**
     * 设磁盘（每挂载点一条）的 jsonb。
     *
     * @param diskJson 磁盘（每挂载点一条）的 jsonb
     */
    public void setDiskJson(String diskJson) {
        this.diskJson = diskJson;
    }

    /**
     * 取网卡（每网卡一条）的 jsonb。
     *
     * @return 网卡（每网卡一条）的 jsonb
     */
    public String getNetJson() {
        return netJson;
    }

    /**
     * 设网卡（每网卡一条）的 jsonb。
     *
     * @param netJson 网卡（每网卡一条）的 jsonb
     */
    public void setNetJson(String netJson) {
        this.netJson = netJson;
    }

    /**
     * 取运行时长（秒），可为 null。
     *
     * @return 运行时长（秒），可为 null
     */
    public Long getUptimeSeconds() {
        return uptimeSeconds;
    }

    /**
     * 设运行时长（秒），可为 null。
     *
     * @param uptimeSeconds 运行时长（秒），可为 null
     */
    public void setUptimeSeconds(Long uptimeSeconds) {
        this.uptimeSeconds = uptimeSeconds;
    }

}
