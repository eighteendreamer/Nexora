package com.nexora.resource.domain.model;

import java.util.List;

/**
 * 一个被发现出来的 Compose 项目。
 *
 * <h2>⚠️ {@code status} 是**带退出码的串**</h2>
 * <p><strong>实测</strong>：{@code "exited(14)"} / {@code "running"} —— 它不是枚举值。
 *
 * <h2>⚠️ {@code configFiles} 在原始输出里是**逗号拼接的串**</h2>
 * <p>而<strong>路径可以含逗号</strong> —— 因此解析后存成<strong>列表</strong>，
 * 「按逗号切」这件事只在解析层发生一次。
 *
 * @param name       项目名 —— **自然键**
 * @param status     状态串（{@code running} / {@code exited(14)}）
 * @param configFiles 配置文件路径（可为空列表）
 */
public record DiscoveredComposeProject(
        ComposeProjectName name, String status, List<String> configFiles) {

    /**
     * 构造并归一化。
     *
     * @param configFiles 文件列表
     */
    public DiscoveredComposeProject {
        configFiles = configFiles == null ? List.of() : List.copyOf(configFiles);
    }
}
