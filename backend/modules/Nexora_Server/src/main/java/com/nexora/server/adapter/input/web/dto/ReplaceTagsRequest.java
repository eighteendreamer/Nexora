package com.nexora.server.adapter.input.web.dto;

import java.util.List;

/**
 * 整体替换服务器标签的请求体（{@code PUT /api/v1/servers/{serverId}/tags}）。
 *
 * <p>⚠️ <strong>是「整体替换」而不是「追加」</strong> ——
 * 空列表表示清空全部标签。
 *
 * @param tagIds 目标标签标识（空表示清空）
 */
public record ReplaceTagsRequest(List<Long> tagIds) {
}
