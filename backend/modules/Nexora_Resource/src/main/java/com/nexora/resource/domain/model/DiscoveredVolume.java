package com.nexora.resource.domain.model;

/**
 * 一个被发现出来的卷。
 *
 * @param name       卷名 —— **自然键**（Docker 保证唯一，且人可读）
 * @param driver     驱动
 * @param scope      作用域
 * @param mountpoint 宿主上的挂载点（可为 {@code null}）
 */
public record DiscoveredVolume(VolumeName name, String driver, String scope, String mountpoint) {
}
