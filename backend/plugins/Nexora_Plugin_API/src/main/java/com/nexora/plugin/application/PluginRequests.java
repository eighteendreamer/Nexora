package com.nexora.plugin.application;

import java.util.List;

/**
 * 本模块的请求体（{@code 04} §3.1 的落点）。
 *
 * <p>⚠️ {@code confirmed} 一律 {@link Boolean}：缺字段 = {@code null} = 未确认 → 428。
 */
public final class PluginRequests {

    private PluginRequests() {
    }

    /**
     * 登记插件。
     *
     * @param pluginId            标识
     * @param name                名称
     * @param version             版本
     * @param author              作者
     * @param apiVersion          契约版本（v1 只有 "1"）
     * @param extensionPoint      扩展点 code
     * @param implementationClass 实现类全限定名
     * @param dependencies        依赖的 pluginId 列表（可空）
     * @param permissions         声明的权限（可空）
     * @param confirmed           二次确认
     */
    @SuppressWarnings("ParameterNumber")
    public record SavePlugin(
            String pluginId,
            String name,
            String version,
            String author,
            String apiVersion,
            String extensionPoint,
            String implementationClass,
            List<String> dependencies,
            List<String> permissions,
            Boolean confirmed) {
    }

    /**
     * 改登记。
     *
     * <p>⚠️ 字段为 {@code null} = **不改**（PATCH 语义）。
     * 但 {@code dependencies} / {@code permissions} 传**空数组** = 清空 —— 与 `null` 不同。
     *
     * @param name                新名称（可空 = 不改）
     * @param pluginVersion       新版本（可空 = 不改）⚠️ 与 {@code lockVersion} 分开命名 —— 都叫 version 会编译不过
     * @param apiVersion          新契约版本（可空 = 不改）
     * @param extensionPoint      新扩展点（可空 = 不改）
     * @param implementationClass 新实现类（可空 = 不改）
     * @param dependencies        新依赖（可空 = 不改；空数组 = 清空）
     * @param permissions         新权限（同上）
     * @param version             期望的乐观锁版本
     * @param confirmed           二次确认
     */
    @SuppressWarnings("ParameterNumber")
    public record UpdatePlugin(
            String name,
            String pluginVersion,
            String author,
            String apiVersion,
            String extensionPoint,
            String implementationClass,
            List<String> dependencies,
            List<String> permissions,
            Long lockVersion,
            Boolean confirmed) {
    }

    /**
     * 启用 / 停用 / 删除的公共体。
     *
     * @param lockVersion 期望的乐观锁版本
     * @param confirmed   二次确认
     */
    public record StateChange(Long lockVersion, Boolean confirmed) {
    }
}
