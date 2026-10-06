package com.nexora.resource.domain.model;

/**
 * 一个容器<strong>加上它的行标识</strong>（操作端点用）。
 *
 * <h2>⚠️ 为什么要单独一个记录（而不是给 {@link DiscoveredContainer} 加 id）</h2>
 * <p>{@link DiscoveredContainer} 是<strong>观测记录</strong>（{@code 02-domain-model} §一）——
 * 它的身份由 Docker 的 {@code containerId} 决定，<strong>与「我们库里的行 id」无关</strong>。
 * <p>把行 id 塞进去会让「这个容器的身份是什么」有两个答案。
 *
 * <h2>⚠️ 行 id 是给「操作端点」用的</h2>
 * <p>{@code DELETE /resource-containers/{containerId}} 里的 {@code containerId}
 * 是<strong>行 id</strong>（短、可反查名字），不是 Docker 的 64 位 id
 * （{@code 04-api-contract} §2.5）。
 *
 * @param rowId     行标识（**接口路径参数用**）
 * @param serverId  服务器标识（**执行命令时要用**）
 * @param container 容器本身
 */
public record ResourceContainerRef(Long rowId, long serverId, DiscoveredContainer container) {

    /**
     * 取容器名（**拼命令用**）。
     *
     * <p>⚠️ 它是经过 {@link DockerName} 白名单校验的（构造时）——
     * 因此可以安全地拼进命令。
     *
     * <p>⚠️ {@code @JsonIgnore}：它是 {@code container.name()} 的<strong>转发</strong>，
     * 不是独立的数据 —— 不加注解会让响应里同时出现 {@code name} 与
     * {@code container.name} <strong>两个同值字段</strong>，而前端只该用后者。
     *
     * @return 容器名
     */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String name() {
        return container.name().value();
    }
}
