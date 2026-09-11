package com.nexora.tenant.domain.model;

import com.nexora.tenant.domain.event.TenantSettingChangedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 租户配置聚合。
 *
 * <p>对应 {@code 02-domain-model.md} §4。与 Tenant 分属不同聚合：
 * 配置项可独立高频变更，放进同一聚合会造成无谓的乐观锁冲突。
 *
 * <p><strong>禁止存放 Secrets</strong>（实施文档 §57）：SSH 凭据、数据库密码、
 * API Token 等必须走统一密钥管理，本聚合只承载非敏感配置。
 */
public class TenantSetting {

    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final SettingKey key;
    private SettingValue value;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private TenantSetting(
            Long id,
            Long tenantId,
            SettingKey key,
            SettingValue value,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.key = Objects.requireNonNull(key, "配置键不能为空");
        this.value = Objects.requireNonNull(value, "配置值不能为空");
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 新建配置项。
     *
     * @param tenantId   租户标识
     * @param key        配置键
     * @param value      配置值
     * @param operatorId 操作人
     * @return 配置聚合
     */
    public static TenantSetting create(
            Long tenantId, SettingKey key, SettingValue value, String operatorId) {
        Instant now = Instant.now();
        return new TenantSetting(null, tenantId, key, value, now, operatorId, now, operatorId);
    }

    /**
     * 从持久化数据恢复。
     *
     * @param id         主键
     * @param tenantId   租户标识
     * @param key        配置键
     * @param value      配置值
     * @param createdAt  创建时间
     * @param createdBy  创建人
     * @param updatedAt  更新时间
     * @param updatedBy  更新人
     * @return 配置聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static TenantSetting rehydrate(
            Long id,
            Long tenantId,
            SettingKey key,
            SettingValue value,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new TenantSetting(id, tenantId, key, value, createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 修改配置值。值未变化时不产生事件。
     *
     * @param newValue   新值
     * @param operatorId 操作人
     */
    public void changeValue(SettingValue newValue, String operatorId) {
        Objects.requireNonNull(newValue, "配置值不能为空");
        String oldRaw = this.value.raw();
        if (this.value.type() == newValue.type() && this.value.sameAs(newValue.raw())) {
            return;
        }
        this.value = newValue;
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
        domainEvents.add(TenantSettingChangedEvent.of(tenantId, key.value(), oldRaw, newValue.raw()));
    }

    /**
     * 取出并清空已收集的领域事件。
     *
     * @return 领域事件列表
     */
    public List<Object> pullDomainEvents() {
        List<Object> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }

    /**
     * 回填主键。
     *
     * @param id 主键
     */
    public void assignId(Long id) {
        this.id = id;
    }

    public Long getId() {
        return id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public SettingKey getKey() {
        return key;
    }

    public SettingValue getValue() {
        return value;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }
}
