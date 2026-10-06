package com.nexora.resource.domain.model;

/**
 * 一个被发现出来的网络。
 *
 * <h2>⚠️ 自然键是 {@code name} 而不是 {@code networkId}</h2>
 * <p><strong>实测</strong>：{@code docker network ls} 的 {@code ID} 在不加
 * {@code --no-trunc} 时是 <strong>12 位</strong>。
 * <p>而 {@code name} 在 Docker 里<strong>保证唯一</strong>，且<strong>人可读</strong>
 * （审计里看得懂）。
 *
 * @param networkId 网络 id（**展示用，不做键**，可为 {@code null}）
 * @param name      网络名 —— **自然键**
 * @param driver    驱动
 * @param scope     作用域
 * @param internal  是否内部网络
 */
public record DiscoveredNetwork(
        String networkId, NetworkName name, String driver, String scope, boolean internal) {
}
