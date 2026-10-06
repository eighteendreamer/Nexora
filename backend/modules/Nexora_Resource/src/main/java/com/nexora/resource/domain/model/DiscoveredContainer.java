package com.nexora.resource.domain.model;

import java.util.List;

/**
 * 一个被发现出来的容器（<strong>观测记录，不是聚合</strong>）。
 *
 * <h2>⚠️ 为什么它不是聚合</h2>
 * <p>平台<strong>不能拒绝</strong>「这台机器上有一个叫 X 的容器」、
 * <strong>不能修改</strong>它 —— 唯一能做的是<strong>如实记录</strong>。
 * 给它做聚合会得到一个「所有方法都是 setter、没有任何校验」的类。
 * <p><strong>判据：「我能不能拒绝这个输入」是区分「聚合」与「观测记录」的唯一问题。</strong>
 * （{@code 02-domain-model} §一）
 *
 * <h2>⚠️ {@code state} 与 {@code statusText} 都要存</h2>
 * <p>{@code state}（{@code running}）是<strong>机器可读的判定依据</strong>；
 * {@code statusText}（{@code Up 2 days}）是<strong>给人看的</strong>，
 * 而且它<strong>每天都在变</strong> —— 因此**绝不进差异判定**。
 * <p>只存 {@code statusText} 会让「容器是不是在跑」变成<strong>解析自然语言</strong>。
 *
 * @param containerId        容器 id（64 位十六进制）—— **自然键**
 * @param name               容器名（取 {@code {{.Names}}} 的第一个，它可能是逗号分隔的）
 * @param imageRef           镜像引用（不是 id）
 * @param state              运行状态
 * @param statusText         人读状态（{@code Up 2 days}）—— 可为 {@code null}，**只展示**
 * @param composeProject     Compose 项目名（非 Compose 容器时为 {@code null}）
 * @param composeService     Compose 服务名（可为 {@code null}）
 * @param composeWorkingDir  Compose 工作目录（可为 {@code null}）
 * @param publishedPorts     已发布的端口映射（可为空列表）
 */
public record DiscoveredContainer(
        ContainerId containerId,
        ContainerName name,
        ImageRef imageRef,
        ContainerState state,
        String statusText,
        ComposeProjectName composeProject,
        String composeService,
        String composeWorkingDir,
        List<PublishedPort> publishedPorts) {

    /**
     * 构造并归一化（列表不可变）。
     *
     * @param publishedPorts 端口列表
     */
    public DiscoveredContainer {
        publishedPorts = publishedPorts == null ? List.of() : List.copyOf(publishedPorts);
    }

    /**
     * 是否来自 Compose（决定它归到哪个应用）。
     *
     * @return {@code true} 表示有 Compose 项目标签
     */
    /**
     * 是否由 Compose 管理。
     *
     * <p>⚠️ {@code @JsonIgnore}：它是<strong>派生</strong>的（{@code composeProject != null}），
     * 不是数据 —— 而 JSON 的形状应当<strong>恰好</strong>是 record 的分量。
     * <p>理由见 {@link PublishedPort#isExposedOnly()}：
     * 多出来的派生属性会让<strong>反序列化失败</strong>，而失败被 catch 成空集合后
     * <strong>不报错</strong>。
     *
     * @return {@code true} 表示有 Compose 项目标签
     */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isComposeManaged() {
        return composeProject != null;
    }
}
