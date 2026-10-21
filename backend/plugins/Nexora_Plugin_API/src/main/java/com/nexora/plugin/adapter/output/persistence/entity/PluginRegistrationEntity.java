package com.nexora.plugin.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 插件登记（{@code platform.plugin_registration}，平台级）。
 *
 * <p>⚠️ {@code permissions} 是<b>声明式</b>的（{@code 01} D2304）：它只用于审核与展示，
 * **不是**运行时边界 —— JDK 21 无法沙箱化第三方代码。
 *
 * <p>⚠️ 两个「版本」：{@code pluginVersion}（业务）与 {@code lockVersion}（乐观锁）。
 * 列名刻意不同 —— 都叫 version 会让「版本不匹配」指向错误的那一个。
 */
@Table(value = "plugin_registration", schema = "platform")
public class PluginRegistrationEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户（恒 0） */
    private Long tenantId;

    /** 插件标识 */
    private String pluginId;

    /** 名称 */
    private String name;

    /** 版本（⚠️ 列名避开乐观锁的 lock_version） */
    private String pluginVersion;

    /** 作者 */
    private String author;

    /** 契约版本 */
    private String apiVersion;

    /** 依赖（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String dependencies;

    /** 声明的权限（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String permissions;

    /** 扩展点 */
    private String extensionPointCode;

    /** 实现类 */
    private String implementationClass;

    /** 是否登记为可用 */
    private Boolean enabled;

    /** 校验通过时间 */
    private Instant validatedAt;

    /** 校验失败原因 */
    private String validationMessage;

    /** 乐观锁版本 */
    private Long lockVersion;

    /** 创建 */
    private Instant createdAt;

    /** 更新 */
    private Instant updatedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户（恒 0） */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户（恒 0） */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 插件标识 */
    public String getPluginId() {
        return pluginId;
    }

    /** @param pluginId 插件标识 */
    public void setPluginId(String pluginId) {
        this.pluginId = pluginId;
    }

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 版本（⚠️ 列名避开乐观锁的 lock_version） */
    public String getPluginVersion() {
        return pluginVersion;
    }

    /** @param pluginVersion 版本（⚠️ 列名避开乐观锁的 lock_version） */
    public void setPluginVersion(String pluginVersion) {
        this.pluginVersion = pluginVersion;
    }

    /** @return 作者 */
    public String getAuthor() {
        return author;
    }

    /** @param author 作者 */
    public void setAuthor(String author) {
        this.author = author;
    }

    /** @return 契约版本 */
    public String getApiVersion() {
        return apiVersion;
    }

    /** @param apiVersion 契约版本 */
    public void setApiVersion(String apiVersion) {
        this.apiVersion = apiVersion;
    }

    /** @return 依赖（jsonb 数组） */
    public String getDependencies() {
        return dependencies;
    }

    /** @param dependencies 依赖（jsonb 数组） */
    public void setDependencies(String dependencies) {
        this.dependencies = dependencies;
    }

    /** @return 声明的权限（jsonb 数组） */
    public String getPermissions() {
        return permissions;
    }

    /** @param permissions 声明的权限（jsonb 数组） */
    public void setPermissions(String permissions) {
        this.permissions = permissions;
    }

    /** @return 扩展点 */
    public String getExtensionPointCode() {
        return extensionPointCode;
    }

    /** @param extensionPointCode 扩展点 */
    public void setExtensionPointCode(String extensionPointCode) {
        this.extensionPointCode = extensionPointCode;
    }

    /** @return 实现类 */
    public String getImplementationClass() {
        return implementationClass;
    }

    /** @param implementationClass 实现类 */
    public void setImplementationClass(String implementationClass) {
        this.implementationClass = implementationClass;
    }

    /** @return 是否登记为可用 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 是否登记为可用 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    /** @return 校验通过时间 */
    public Instant getValidatedAt() {
        return validatedAt;
    }

    /** @param validatedAt 校验通过时间 */
    public void setValidatedAt(Instant validatedAt) {
        this.validatedAt = validatedAt;
    }

    /** @return 校验失败原因 */
    public String getValidationMessage() {
        return validationMessage;
    }

    /** @param validationMessage 校验失败原因 */
    public void setValidationMessage(String validationMessage) {
        this.validationMessage = validationMessage;
    }

    /** @return 乐观锁版本 */
    public Long getLockVersion() {
        return lockVersion;
    }

    /** @param lockVersion 乐观锁版本 */
    public void setLockVersion(Long lockVersion) {
        this.lockVersion = lockVersion;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
