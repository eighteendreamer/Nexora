package com.nexora.notification.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * Provider 持久化实体，对应 {@code platform.notification_provider}（{@code V2000}）。
 *
 * <p>⚠️⚠️ <strong>{@code configJson} 是 {@code jsonb}，必须显式指定
 * {@link JsonbStringTypeHandler}</strong>：默认的 {@code StringTypeHandler} 用
 * {@code setString} 绑定 → PG 把它声明成 {@code varchar} →
 * {@code varchar} 不能隐式转 {@code jsonb} → 保存直接失败
 * （与 M04/M06 踩过的是同一个坑）。
 *
 * <p>⚠️⚠️ <strong>本表没有、也不得有凭据列</strong>（{@code 02} §四 第 4 条）——
 * {@code credentialRef} 存的是<strong>密钥管理里的键名</strong>，不是凭据本身。
 * 守卫测试用<strong>反射扫字段名</strong>守住这一点（{@code 02} §七 第 5 条）。
 *
 * <p>⚠️ 库层的 {@code ck_notification_provider_config_no_secret} 是<strong>兜底</strong>
 * （拒绝 {@code password} / {@code secret} / {@code apiKey} / {@code api_key} / {@code token} 键），
 * 真正的守卫在 Java 侧（{@code ProviderConfig}）。
 */
@Table(value = "notification_provider", schema = "platform")
public class NotificationProviderEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 渠道（EMAIL / SMS / WEBHOOK；**不含 IN_APP**） */
    private String channel;

    /** 编码（租户 + 渠道内唯一） */
    private String code;

    /** 凭据在密钥管理里的**键名**（不是凭据本身） */
    private String credentialRef;

    /**
     * 非敏感配置（jsonb 对象）。
     *
     * <p>⚠️⚠️ <strong>必须显式写列名 {@code config}</strong> ——
     * 字段名 {@code configJson} 经 camelToUnderline 会得到 {@code config_json}，
     * 而**列叫 {@code config}** → 会写到**不存在的列**上：
     * {@code ERROR: column "config_json" of relation "notification_provider" does not exist}。
     * ⚠️ 这与 M06 的 {@code ProjectViewEntity} 是同一个坑的**两个方向**
     * （那里是「列叫 {@code filter_json}，所以字段必须叫 {@code filterJson}」）。
     *
     * <p>⚠️ 字段名保留 {@code Json} 后缀是为了**表明类型是 JSON 文本**（不是 Map）；
     * 列名与字段名不一致时，**显式写 {@code value}** 比改名更清楚。
     */
    @Column(value = "config", typeHandler = JsonbStringTypeHandler.class)
    private String configJson;

    /** 是否启用 */
    private Boolean enabled;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

    /** 更新时刻 */
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getCredentialRef() {
        return credentialRef;
    }

    public void setCredentialRef(String credentialRef) {
        this.credentialRef = credentialRef;
    }

    public String getConfigJson() {
        return configJson;
    }

    public void setConfigJson(String configJson) {
        this.configJson = configJson;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
