package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 修改岗位请求。
 *
 * <p>为 {@code null} 的字段视为「未提供」而保持原值（PATCH 语义）。
 *
 * @param name        岗位名称，可为空表示不修改
 * @param level       职级，可为空表示不修改
 * @param description 描述，可为空表示不修改
 */
public record UpdatePositionRequest(
        @Size(max = 64, message = "岗位名称不能超过 64 个字符") String name,
        @Positive(message = "职级必须为正整数") Integer level,
        @Size(max = 512, message = "描述不能超过 512 个字符") String description) {
}
