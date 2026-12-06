package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 服务器持久化实体，对应 {@code infra.server}（{@code V1000}）。
 *
 * <p>⚠️ <strong>{@code osInfo} 是 jsonb 列</strong>，写入必须走
 * {@link com.nexora.core.common.persistence.JsonbStringTypeHandler} ——
 * MyBatis 默认的 {@code StringTypeHandler} 用 {@code setString} 绑定，
 * PostgreSQL 会把它声明为 {@code varchar}，而 {@code varchar}
 * <strong>不能隐式转成 {@code jsonb}</strong>，插入直接失败。
 *
 * <p><strong>这正是 M04 踩过的坑</strong>（jsonb 列用 varchar 写 →
 * PostgreSQL 静默拒绝 → 功能从交付起就是坏的）。
 * {@code 00-scope.md} §5 第 1 条把它列为 M10 必须避免的第一条。
 *
 * <p><strong>{@code onlineStatus} 存字符串</strong>（不是 ordinal）：
 * 库层 {@code ck_server_online_status} 按字符串校验，
 * 且枚举顺序将来可能调整 —— 存序号会让「加一个状态值」变成静默的数据错位。
 */
@Table(value = "server", schema = "infra")
public class ServerEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 名称 */
    private String name;

    /** 地址（IPv4 / IPv6 / 域名） */
    private String host;

    /** SSH 端口 */
    private Integer port;

    /** SSH 用户名 */
    private String sshUser;

    /** 凭据标识，可为 null（允许先登记后配凭据） */
    private Long credentialId;

    /** 分组标识，可为 null */
    private Long groupId;

    /** 环境（DEV / STAGING / PROD） */
    private String environment;

    /** 描述 */
    private String description;

    /** 内网 IP */
    private String privateIp;

    /** 云厂商 / 机房 */
    private String cloudProvider;

    /** 地域 / 可用区 */
    private String region;

    /** 负责人 */
    private String ownerName;

    /** 在线状态（ONLINE / OFFLINE / UNKNOWN） */
    private String onlineStatus;

    /** 最近一次心跳时间，可为 null */
    private Instant lastSeenAt;

    /** 主机密钥算法，可为 null */
    private String hostKeyAlgorithm;

    /** 主机密钥指纹（43 字符 Base64，无填充），可为 null */
    private String hostKeySha256;

    /** 指纹首次见到时间，可为 null */
    private Instant hostKeyFirstSeenAt;

    /** OS 信息（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String osInfo;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 创建人 */
    private String createdBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** 更新人 */
    private String updatedBy;

    /** 软删除时间，可为 null */
    private Instant deletedAt;

    /** 删除人，可为 null */
    private String deletedBy;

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
     * 取名称。
     *
     * @return 名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设名称。
     *
     * @param name 名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 取地址（IPv4 / IPv6 / 域名）。
     *
     * @return 地址（IPv4 / IPv6 / 域名）
     */
    public String getHost() {
        return host;
    }

    /**
     * 设地址（IPv4 / IPv6 / 域名）。
     *
     * @param host 地址（IPv4 / IPv6 / 域名）
     */
    public void setHost(String host) {
        this.host = host;
    }

    /**
     * 取SSH 端口。
     *
     * @return SSH 端口
     */
    public Integer getPort() {
        return port;
    }

    /**
     * 设SSH 端口。
     *
     * @param port SSH 端口
     */
    public void setPort(Integer port) {
        this.port = port;
    }

    /**
     * 取SSH 用户名。
     *
     * @return SSH 用户名
     */
    public String getSshUser() {
        return sshUser;
    }

    /**
     * 设SSH 用户名。
     *
     * @param sshUser SSH 用户名
     */
    public void setSshUser(String sshUser) {
        this.sshUser = sshUser;
    }

    /**
     * 取凭据标识，可为 null（允许先登记后配凭据）。
     *
     * @return 凭据标识，可为 null（允许先登记后配凭据）
     */
    public Long getCredentialId() {
        return credentialId;
    }

    /**
     * 设凭据标识，可为 null（允许先登记后配凭据）。
     *
     * @param credentialId 凭据标识，可为 null（允许先登记后配凭据）
     */
    public void setCredentialId(Long credentialId) {
        this.credentialId = credentialId;
    }

    /**
     * 取分组标识，可为 null。
     *
     * @return 分组标识，可为 null
     */
    public Long getGroupId() {
        return groupId;
    }

    /**
     * 设分组标识，可为 null。
     *
     * @param groupId 分组标识，可为 null
     */
    public void setGroupId(Long groupId) {
        this.groupId = groupId;
    }

    /**
     * 取环境（DEV / STAGING / PROD）。
     *
     * @return 环境（DEV / STAGING / PROD）
     */
    public String getEnvironment() {
        return environment;
    }

    /**
     * 设环境（DEV / STAGING / PROD）。
     *
     * @param environment 环境（DEV / STAGING / PROD）
     */
    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    /**
     * 取描述。
     *
     * @return 描述
     */
    public String getDescription() {
        return description;
    }

    /**
     * 设描述。
     *
     * @param description 描述
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * 取内网 IP。
     *
     * @return 内网 IP
     */
    public String getPrivateIp() {
        return privateIp;
    }

    /**
     * 设内网 IP。
     *
     * @param privateIp 内网 IP
     */
    public void setPrivateIp(String privateIp) {
        this.privateIp = privateIp;
    }

    /**
     * 取云厂商。
     *
     * @return 云厂商
     */
    public String getCloudProvider() {
        return cloudProvider;
    }

    /**
     * 设云厂商。
     *
     * @param cloudProvider 云厂商
     */
    public void setCloudProvider(String cloudProvider) {
        this.cloudProvider = cloudProvider;
    }

    /**
     * 取地域。
     *
     * @return 地域
     */
    public String getRegion() {
        return region;
    }

    /**
     * 设地域。
     *
     * @param region 地域
     */
    public void setRegion(String region) {
        this.region = region;
    }

    /**
     * 取负责人。
     *
     * @return 负责人
     */
    public String getOwnerName() {
        return ownerName;
    }

    /**
     * 设负责人。
     *
     * @param ownerName 负责人
     */
    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    /**
     * 取在线状态（ONLINE / OFFLINE / UNKNOWN）。
     *
     * @return 在线状态（ONLINE / OFFLINE / UNKNOWN）
     */
    public String getOnlineStatus() {
        return onlineStatus;
    }

    /**
     * 设在线状态（ONLINE / OFFLINE / UNKNOWN）。
     *
     * @param onlineStatus 在线状态（ONLINE / OFFLINE / UNKNOWN）
     */
    public void setOnlineStatus(String onlineStatus) {
        this.onlineStatus = onlineStatus;
    }

    /**
     * 取最近一次心跳时间，可为 null。
     *
     * @return 最近一次心跳时间，可为 null
     */
    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    /**
     * 设最近一次心跳时间，可为 null。
     *
     * @param lastSeenAt 最近一次心跳时间，可为 null
     */
    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }

    /**
     * 取主机密钥算法，可为 null。
     *
     * @return 主机密钥算法，可为 null
     */
    public String getHostKeyAlgorithm() {
        return hostKeyAlgorithm;
    }

    /**
     * 设主机密钥算法，可为 null。
     *
     * @param hostKeyAlgorithm 主机密钥算法，可为 null
     */
    public void setHostKeyAlgorithm(String hostKeyAlgorithm) {
        this.hostKeyAlgorithm = hostKeyAlgorithm;
    }

    /**
     * 取主机密钥指纹（43 字符 Base64，无填充），可为 null。
     *
     * @return 主机密钥指纹（43 字符 Base64，无填充），可为 null
     */
    public String getHostKeySha256() {
        return hostKeySha256;
    }

    /**
     * 设主机密钥指纹（43 字符 Base64，无填充），可为 null。
     *
     * @param hostKeySha256 主机密钥指纹（43 字符 Base64，无填充），可为 null
     */
    public void setHostKeySha256(String hostKeySha256) {
        this.hostKeySha256 = hostKeySha256;
    }

    /**
     * 取指纹首次见到时间，可为 null。
     *
     * @return 指纹首次见到时间，可为 null
     */
    public Instant getHostKeyFirstSeenAt() {
        return hostKeyFirstSeenAt;
    }

    /**
     * 设指纹首次见到时间，可为 null。
     *
     * @param hostKeyFirstSeenAt 指纹首次见到时间，可为 null
     */
    public void setHostKeyFirstSeenAt(Instant hostKeyFirstSeenAt) {
        this.hostKeyFirstSeenAt = hostKeyFirstSeenAt;
    }

    /**
     * 取OS 信息（jsonb）。
     *
     * @return OS 信息（jsonb）
     */
    public String getOsInfo() {
        return osInfo;
    }

    /**
     * 设OS 信息（jsonb）。
     *
     * @param osInfo OS 信息（jsonb）
     */
    public void setOsInfo(String osInfo) {
        this.osInfo = osInfo;
    }

    /**
     * 取乐观锁版本。
     *
     * @return 乐观锁版本
     */
    public Long getVersion() {
        return version;
    }

    /**
     * 设乐观锁版本。
     *
     * @param version 乐观锁版本
     */
    public void setVersion(Long version) {
        this.version = version;
    }

    /**
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * 设创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String getCreatedBy() {
        return createdBy;
    }

    /**
     * 设创建人。
     *
     * @param createdBy 创建人
     */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /**
     * 取更新时间。
     *
     * @return 更新时间
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 设更新时间。
     *
     * @param updatedAt 更新时间
     */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * 取更新人。
     *
     * @return 更新人
     */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /**
     * 设更新人。
     *
     * @param updatedBy 更新人
     */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    /**
     * 取软删除时间，可为 null。
     *
     * @return 软删除时间，可为 null
     */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /**
     * 设软删除时间，可为 null。
     *
     * @param deletedAt 软删除时间，可为 null
     */
    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    /**
     * 取删除人，可为 null。
     *
     * @return 删除人，可为 null
     */
    public String getDeletedBy() {
        return deletedBy;
    }

    /**
     * 设删除人，可为 null。
     *
     * @param deletedBy 删除人，可为 null
     */
    public void setDeletedBy(String deletedBy) {
        this.deletedBy = deletedBy;
    }

}
