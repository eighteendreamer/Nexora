package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.Size;

/**
 * 修改团队请求。
 *
 * <p>为 {@code null} 的字段视为「未提供」而保持原值（PATCH 语义）。
 *
 * @param name        团队名称，可为空表示不修改
 * @param description 描述，可为空表示不修改
 */
public record UpdateTeamRequest(
        @Size(max = 64, message = "团队名称不能超过 64 个字符") String name,
        @Size(max = 512, message = "描述不能超过 512 个字符") String description) {
}
