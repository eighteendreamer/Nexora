package com.nexora.server.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 改分组的请求体（{@code PUT /api/v1/servers/{serverId}/group}）。
 *
 * <p>⚠️ {@code groupId = null} 表示<strong>未分组</strong>。
 *
 * <p>⚠️ {@code version} 的 {@code @NotNull} 理由见
 * {@link UpdateServerRequest}：缺少它应当是 <strong>400</strong>（请求不完整），
 * 而不是 <strong>409</strong>（状态冲突）。
 *
 * @param groupId 分组标识，{@code null} 表示未分组
 * @param version 乐观锁版本（**必填**）
 */
public record AssignGroupRequest(
        Long groupId,
        @NotNull(message = "缺少版本号（乐观锁需要它）")
        Long version) {
}
