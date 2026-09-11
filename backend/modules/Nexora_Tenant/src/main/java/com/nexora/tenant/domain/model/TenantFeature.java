package com.nexora.tenant.domain.model;

import com.nexora.tenant.domain.event.TenantFeatureChangedEvent;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 租户功能开关聚合。
 *
 * <p>对应 {@code 02-domain-model.md} §5。与 {@link TenantSetting} 分开建聚合：
 * 配置项是长期稳定参数，开关是随时可调整的灰度能力，且开关通常附带
 * 结构化的 {@code config}，合并会让语义混杂。
 *
 * <p>本模块交付后，{@code Nexora_Core} 中基于配置文件的
 * {@code FeatureFlagService} 默认实现将被替换为读取本聚合的实现，
 * 解析顺序保持为：租户覆盖 -&gt; 全局配置 -&gt; 默认关闭。
 */
public class TenantFeature {

    private final List<Object> domainEvents = new ArrayList<>();

    private Long id;
    private final Long tenantId;
    private final FeatureKey featureKey;
    private boolean enabled;
    private String config;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    private TenantFeature(
            Long id,
            Long tenantId,
            FeatureKey featureKey,
            boolean enabled,
            String config,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        this.id = id;
        this.tenantId = Objects.requireNonNull(tenantId, "租户标识不能为空");
        this.featureKey = Objects.requireNonNull(featureKey, "功能开关标识不能为空");
        this.enabled = enabled;
        this.config = config;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    /**
     * 新建功能开关。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @param enabled    是否启用
     * @param config     附加配置（JSON），可为 {@code null}
     * @param operatorId 操作人
     * @return 开关聚合
     */
    public static TenantFeature create(
            Long tenantId, FeatureKey featureKey, boolean enabled, String config, String operatorId) {
        Instant now = Instant.now();
        return new TenantFeature(
                null, tenantId, featureKey, enabled, config, now, operatorId, now, operatorId);
    }

    /**
     * 从持久化数据恢复。
     *
     * @param id         主键
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @param enabled    是否启用
     * @param config     附加配置
     * @param createdAt  创建时间
     * @param createdBy  创建人
     * @param updatedAt  更新时间
     * @param updatedBy  更新人
     * @return 开关聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static TenantFeature rehydrate(
            Long id,
            Long tenantId,
            FeatureKey featureKey,
            boolean enabled,
            String config,
            Instant createdAt,
            String createdBy,
            Instant updatedAt,
            String updatedBy) {
        return new TenantFeature(
                id, tenantId, featureKey, enabled, config, createdAt, createdBy, updatedAt, updatedBy);
    }

    /**
     * 变更开关。状态与配置都未变化时不产生事件。
     *
     * @param newEnabled 新的启用状态
     * @param newConfig  新的附加配置
     * @param operatorId 操作人
     */
    public void change(boolean newEnabled, String newConfig, String operatorId) {
        boolean unchanged = this.enabled == newEnabled && Objects.equals(this.config, newConfig);
        if (unchanged) {
            return;
        }
        this.enabled = newEnabled;
        this.config = newConfig;
        touch(operatorId);
        domainEvents.add(TenantFeatureChangedEvent.of(tenantId, featureKey.value(), newEnabled));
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

    public FeatureKey getFeatureKey() {
        return featureKey;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getConfig() {
        return config;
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

    private void touch(String operatorId) {
        this.updatedAt = Instant.now();
        this.updatedBy = operatorId;
    }
}
