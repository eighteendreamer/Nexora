package com.nexora.plugin.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.plugin.domain.PluginErrorCode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 插件登记聚合（{@code 02} §4.2 —— 平台级，{@code tenantId} 恒 0）。
 *
 * <h2>⚠️⚠️ 它不是「运行时插件」</h2>
 * <p>本类只描述**平台认不认这条登记**（{@code 01} D2301/D2308）：
 * 不装载代码、不实例化实现类、不影响任何模块的运行时。
 *
 * <h2>⚠️ 校验结果与启用是<b>联动</b>的</h2>
 * <ul>
 *   <li>改元数据 → 校验结果作废 **且自动停用**（{@link #changeMetadata}）；</li>
 *   <li>启用 → 必须有 {@code validatedAt}（{@link #enable} 抛 428）。</li>
 * </ul>
 * <p>⚠️ 若只清校验而不停用，就会出现「改了实现类，但仍处于可用」——
 * 那是最糟的一种：**看起来验过了**。
 */
public final class PluginRegistration {

    /** 依赖列表的上限（防「一次依赖 50 个」这种明显异常）。 */
    public static final int MAX_DEPENDENCIES = 20;

    /** 声明权限列表的上限。 */
    public static final int MAX_PERMISSIONS = 50;

    private final Long id;
    private final long tenantId;
    private final PluginId pluginId;
    private final PluginName name;
    private final PluginVersion version;
    private final PluginAuthor author;
    private final PluginApiVersion apiVersion;
    private final List<String> dependencies;
    private final List<PluginPermission> permissions;
    private final ExtensionPointCode extensionPointCode;
    private final ImplementationClass implementationClass;
    private final boolean enabled;
    private final Instant validatedAt;
    private final String validationMessage;
    private final long lockVersion;
    private final Instant createdAt;
    private final Instant updatedAt;

    @SuppressWarnings("ParameterNumber")
    private PluginRegistration(
            Long id,
            long tenantId,
            PluginId pluginId,
            PluginName name,
            PluginVersion version,
            PluginAuthor author,
            PluginApiVersion apiVersion,
            List<String> dependencies,
            List<PluginPermission> permissions,
            ExtensionPointCode extensionPointCode,
            ImplementationClass implementationClass,
            boolean enabled,
            Instant validatedAt,
            String validationMessage,
            long lockVersion,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.pluginId = pluginId;
        this.name = name;
        this.version = version;
        this.author = author;
        this.apiVersion = apiVersion;
        this.dependencies = List.copyOf(dependencies);
        this.permissions = List.copyOf(permissions);
        this.extensionPointCode = extensionPointCode;
        this.implementationClass = implementationClass;
        this.enabled = enabled;
        this.validatedAt = validatedAt;
        this.validationMessage = validationMessage;
        this.lockVersion = lockVersion;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 登记（未落库）。
     *
     * <p>⚠️ 新建时 {@code enabled=false}、{@code validatedAt=null}：
     * 必须走一次校验才能启用（{@code 04} §3.1）。
     *
     * @param pluginId            标识
     * @param name                名称
     * @param version             版本
     * @param author              作者
     * @param apiVersion          契约版本
     * @param extensionPointCode  扩展点
     * @param implementationClass 实现类
     * @param dependencies        依赖（可空 → 空数组）
     * @param permissions         声明的权限（可空 → 空数组）
     * @param now                 时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static PluginRegistration create(
            PluginId pluginId,
            PluginName name,
            PluginVersion version,
            PluginAuthor author,
            PluginApiVersion apiVersion,
            ExtensionPointCode extensionPointCode,
            ImplementationClass implementationClass,
            List<String> dependencies,
            List<String> permissions,
            Instant now) {
        return new PluginRegistration(
                null, 0L, pluginId, name, version, author, apiVersion,
                normalizeDependencies(dependencies), normalizePermissions(permissions),
                extensionPointCode, implementationClass, false, null, null, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id                  标识
     * @param tenantId            租户（恒 0）
     * @param pluginId            标识
     * @param name                名称
     * @param version             版本
     * @param author              作者
     * @param apiVersion          契约版本
     * @param dependencies        依赖
     * @param permissions         权限
     * @param extensionPointCode  扩展点
     * @param implementationClass 实现类
     * @param enabled             是否可用
     * @param validatedAt         校验通过时间
     * @param validationMessage   校验失败原因
     * @param lockVersion         乐观锁
     * @param createdAt           创建
     * @param updatedAt           更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static PluginRegistration restore(
            Long id,
            long tenantId,
            String pluginId,
            String name,
            String version,
            String author,
            String apiVersion,
            List<String> dependencies,
            List<String> permissions,
            String extensionPointCode,
            String implementationClass,
            boolean enabled,
            Instant validatedAt,
            String validationMessage,
            long lockVersion,
            Instant createdAt,
            Instant updatedAt) {
        return new PluginRegistration(
                id, tenantId, PluginId.of(pluginId), PluginName.of(name), PluginVersion.of(version),
                PluginAuthor.of(author), PluginApiVersion.parse(apiVersion),
                normalizeDependencies(dependencies), normalizePermissions(permissions),
                ExtensionPointCode.of(extensionPointCode),
                ImplementationClass.of(implementationClass),
                enabled, validatedAt, validationMessage, lockVersion, createdAt, updatedAt);
    }

    /**
     * ⚠️ 改元数据 → <b>校验结果作废 + 自动停用</b>（{@code 04} §3.2）。
     *
     * @param newName                 新名称
     * @param newVersion              新版本
     * @param newAuthor               新作者
     * @param newApiVersion           新契约版本
     * @param newExtensionPointCode   新扩展点
     * @param newImplementationClass  新实现类
     * @param newDependencies         新依赖
     * @param newPermissions          新权限
     * @param now                     时间
     * @return 新实例
     */
    @SuppressWarnings("ParameterNumber")
    public PluginRegistration changeMetadata(
            PluginName newName,
            PluginVersion newVersion,
            PluginAuthor newAuthor,
            PluginApiVersion newApiVersion,
            ExtensionPointCode newExtensionPointCode,
            ImplementationClass newImplementationClass,
            List<String> newDependencies,
            List<String> newPermissions,
            Instant now) {
        return new PluginRegistration(
                id, tenantId, pluginId, newName, newVersion, newAuthor, newApiVersion,
                normalizeDependencies(newDependencies), normalizePermissions(newPermissions),
                newExtensionPointCode, newImplementationClass,
                // ⚠️ 这两行是重点：校验结果清空 + 停用
                false, null, null, lockVersion, createdAt, now);
    }

    /**
     * 校验通过。
     *
     * @param now 时间
     * @return 新实例
     */
    public PluginRegistration markValidated(Instant now) {
        return new PluginRegistration(
                id, tenantId, pluginId, name, version, author, apiVersion, dependencies,
                permissions, extensionPointCode, implementationClass, enabled, now, null,
                lockVersion, createdAt, now);
    }

    /**
     * 校验不通过（⚠️ 同时把 {@code enabled} 置 false —— 不能出现「校验失败但仍可用」）。
     *
     * @param message 原因
     * @param now     时间
     * @return 新实例
     */
    public PluginRegistration markValidationFailed(String message, Instant now) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("校验失败必须给出原因");
        }
        return new PluginRegistration(
                id, tenantId, pluginId, name, version, author, apiVersion, dependencies,
                permissions, extensionPointCode, implementationClass, false, null,
                truncate(message), lockVersion, createdAt, now);
    }

    /**
     * 登记为可用。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 未校验（428）
     */
    public PluginRegistration enable(Instant now) {
        if (validatedAt == null) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_NOT_VALIDATED, "请先校验通过，再登记为可用");
        }
        return new PluginRegistration(
                id, tenantId, pluginId, name, version, author, apiVersion, dependencies,
                permissions, extensionPointCode, implementationClass, true, validatedAt,
                validationMessage, lockVersion, createdAt, now);
    }

    /**
     * 停用。
     *
     * @param now 时间
     * @return 新实例
     */
    public PluginRegistration disable(Instant now) {
        return new PluginRegistration(
                id, tenantId, pluginId, name, version, author, apiVersion, dependencies,
                permissions, extensionPointCode, implementationClass, false, validatedAt,
                validationMessage, lockVersion, createdAt, now);
    }

    /**
     * 是否已校验通过。
     *
     * @return {@code true} 表示 {@code validatedAt} 非空
     */
    public boolean isValidated() {
        return validatedAt != null;
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户（恒 0） */
    public long tenantId() {
        return tenantId;
    }

    /** @return 插件标识 */
    public PluginId pluginId() {
        return pluginId;
    }

    /** @return 名称 */
    public PluginName name() {
        return name;
    }

    /** @return 版本 */
    public PluginVersion version() {
        return version;
    }

    /** @return 作者 */
    public PluginAuthor author() {
        return author;
    }

    /** @return 契约版本 */
    public PluginApiVersion apiVersion() {
        return apiVersion;
    }

    /** @return 依赖（不可变） */
    public List<String> dependencies() {
        return dependencies;
    }

    /** @return 声明的权限（⚠️ 声明式，不强制） */
    public List<PluginPermission> permissions() {
        return permissions;
    }

    /** @return 扩展点 */
    public ExtensionPointCode extensionPointCode() {
        return extensionPointCode;
    }

    /** @return 实现类 */
    public ImplementationClass implementationClass() {
        return implementationClass;
    }

    /** @return 是否登记为可用 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 校验通过时间（未校验 → null） */
    public Instant validatedAt() {
        return validatedAt;
    }

    /** @return 校验失败原因 */
    public String validationMessage() {
        return validationMessage;
    }

    /** @return 乐观锁版本 */
    public long lockVersion() {
        return lockVersion;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    /**
     * ⚠️ 依赖归一：{@code null} → 空数组。
     *
     * <p>「没填」与「没有」在审核时含义不同（{@code 02} §4.2），
     * 但**存进库的必须是同一种形状**（空数组），否则查询与包含判断都要处理两种。
     *
     * @param raw 原始列表
     * @return 归一后的列表
     */
    private static List<String> normalizeDependencies(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String item : raw) {
            if (item != null && !item.isBlank()) {
                cleaned.add(PluginId.of(item).value());
            }
        }
        if (cleaned.size() > MAX_DEPENDENCIES) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "依赖最多 " + MAX_DEPENDENCIES + " 个");
        }
        return cleaned;
    }

    private static List<PluginPermission> normalizePermissions(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<PluginPermission> cleaned = new ArrayList<>();
        for (String item : raw) {
            if (item != null && !item.isBlank()) {
                cleaned.add(PluginPermission.of(item));
            }
        }
        if (cleaned.size() > MAX_PERMISSIONS) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "声明的权限最多 " + MAX_PERMISSIONS + " 个");
        }
        return cleaned;
    }

    private static String truncate(String message) {
        String trimmed = message.trim();
        // 与库层 VARCHAR(500) 一致
        return trimmed.length() <= 500 ? trimmed : trimmed.substring(0, 500);
    }
}
