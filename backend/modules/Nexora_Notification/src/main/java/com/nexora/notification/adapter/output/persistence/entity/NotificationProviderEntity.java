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
 * <p>⚠️⚠️ <strong>本表没有、也不得有<u>明文</u>凭据</strong>（{@code 02} §四 第 4 条）——
 * {@code credentialRef} 存的是<strong>密钥管理里的键名</strong>（⚠️ 2026-10-31 起已废弃），
 * {@code encryptedSecret} 存的是 {@code SecretCipher} 产出的<strong>密文</strong>。
 * 守卫测试用<strong>反射扫字段名</strong>守住 {@code ProviderConfig} 那两个分量
 * （{@code 02} §七 第 5 条）—— 密文<strong>不进</strong> {@code ProviderConfig}。
 *
 * <p>⚠️⚠️ <strong>{@code encryptedSecret} <u>不在</u> {@code toEntity(聚合)} 里</strong>：
 * 聚合不持有凭据，因此映射出来恒为 {@code null}，而
 * {@code updateByQuery(entity, false, …)} 的 {@code false} 表示
 * <strong>不忽略 null</strong>（{@code MEMORY.md}：置空要用 {@code false}）——
 * 也就是说，若不特殊处理，<b>每次改 Provider 配置都会把凭据静默清空</b>，
 * 于是「改个端口」→ 投递开始失败，而<b>没有人改过凭据</b>。
 * 因此 {@code updateWithVersion} 里显式把库里现有的密文搬回来，
 * 并有一条测试钉住这件事（{@code NotificationProviderSecretTest}）。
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

    /** 凭据在密钥管理里的**键名**（⚠️ 2026-10-31 起已废弃，见 {@code V2003}） */
    private String credentialRef;

    /**
     * 凭据密文（{@code SecretCipher} 产出，形如 {@code v1:base64(nonce||ct||tag)}）。
     *
     * <p>⚠️ 明文永不落库：库层 {@code ck_notification_provider_secret_shape}
     * 要求它要么为 NULL，要么以 {@code v<n>:} 开头 —— 把明文塞进来会直接被拒。
     */
    private String encryptedSecret;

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

    /**
     * 取凭据密文。
     *
     * @return 密文；未配置时为 {@code null}
     */
    public String getEncryptedSecret() {
        return encryptedSecret;
    }

    /**
     * 设置凭据密文。
     *
     * @param encryptedSecret 密文；{@code null} 表示清空
     */
    public void setEncryptedSecret(String encryptedSecret) {
        this.encryptedSecret = encryptedSecret;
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
