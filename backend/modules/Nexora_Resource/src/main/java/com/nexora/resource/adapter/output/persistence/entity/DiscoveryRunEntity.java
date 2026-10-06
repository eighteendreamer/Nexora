package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 发现轮次实体，对应 {@code infra.discovery_run}（{@code V1101}）。
 *
 * <p>⚠️ {@code PARTIAL} 是<strong>常态</strong>（机器上没装 Docker/Nginx 是正常情况）。
 * <p>⚠️ 各计数进<strong>审计与事件载荷</strong> —— 只给数量不给清单。
 */
@Table(value = "discovery_run", schema = "infra")
public class DiscoveryRunEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 状态 */
    private String status;

    /** 开始时间 */
    private Instant startedAt;

    /** 结束时间 */
    private Instant finishedAt;

    /** 触发来源 */
    private String triggerSource;

    /** 容器数 */
    private Integer containerCount;

    /** 镜像数 */
    private Integer imageCount;

    /** 卷数 */
    private Integer volumeCount;

    /** 网络数 */
    private Integer networkCount;

    /** Compose 项目数 */
    private Integer composeCount;

    /** Nginx 站点数 */
    private Integer nginxSiteCount;

    /** 触发者 */
    private String triggeredBy;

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
     * 取状态。
     *
     * @return 状态
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设状态。
     *
     * @param status 状态
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 取开始时间。
     *
     * @return 开始时间
     */
    public Instant getStartedAt() {
        return startedAt;
    }

    /**
     * 设开始时间。
     *
     * @param startedAt 开始时间
     */
    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    /**
     * 取结束时间。
     *
     * @return 结束时间
     */
    public Instant getFinishedAt() {
        return finishedAt;
    }

    /**
     * 设结束时间。
     *
     * @param finishedAt 结束时间
     */
    public void setFinishedAt(Instant finishedAt) {
        this.finishedAt = finishedAt;
    }

    /**
     * 取触发来源。
     *
     * @return 触发来源
     */
    public String getTriggerSource() {
        return triggerSource;
    }

    /**
     * 设触发来源。
     *
     * @param triggerSource 触发来源
     */
    public void setTriggerSource(String triggerSource) {
        this.triggerSource = triggerSource;
    }

    /**
     * 取容器数。
     *
     * @return 容器数
     */
    public Integer getContainerCount() {
        return containerCount;
    }

    /**
     * 设容器数。
     *
     * @param containerCount 容器数
     */
    public void setContainerCount(Integer containerCount) {
        this.containerCount = containerCount;
    }

    /**
     * 取镜像数。
     *
     * @return 镜像数
     */
    public Integer getImageCount() {
        return imageCount;
    }

    /**
     * 设镜像数。
     *
     * @param imageCount 镜像数
     */
    public void setImageCount(Integer imageCount) {
        this.imageCount = imageCount;
    }

    /**
     * 取卷数。
     *
     * @return 卷数
     */
    public Integer getVolumeCount() {
        return volumeCount;
    }

    /**
     * 设卷数。
     *
     * @param volumeCount 卷数
     */
    public void setVolumeCount(Integer volumeCount) {
        this.volumeCount = volumeCount;
    }

    /**
     * 取网络数。
     *
     * @return 网络数
     */
    public Integer getNetworkCount() {
        return networkCount;
    }

    /**
     * 设网络数。
     *
     * @param networkCount 网络数
     */
    public void setNetworkCount(Integer networkCount) {
        this.networkCount = networkCount;
    }

    /**
     * 取Compose 项目数。
     *
     * @return Compose 项目数
     */
    public Integer getComposeCount() {
        return composeCount;
    }

    /**
     * 设Compose 项目数。
     *
     * @param composeCount Compose 项目数
     */
    public void setComposeCount(Integer composeCount) {
        this.composeCount = composeCount;
    }

    /**
     * 取Nginx 站点数。
     *
     * @return Nginx 站点数
     */
    public Integer getNginxSiteCount() {
        return nginxSiteCount;
    }

    /**
     * 设Nginx 站点数。
     *
     * @param nginxSiteCount Nginx 站点数
     */
    public void setNginxSiteCount(Integer nginxSiteCount) {
        this.nginxSiteCount = nginxSiteCount;
    }

    /**
     * 取触发者。
     *
     * @return 触发者
     */
    public String getTriggeredBy() {
        return triggeredBy;
    }

    /**
     * 设触发者。
     *
     * @param triggeredBy 触发者
     */
    public void setTriggeredBy(String triggeredBy) {
        this.triggeredBy = triggeredBy;
    }
}
