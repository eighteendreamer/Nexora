package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 创建岗位请求。
 *
 * @param code        岗位编码，企业内唯一
 * @param name        岗位名称
 * @param level       职级，可为空
 * @param description 描述，可为空
 */
public record CreatePositionRequest(
        @NotBlank(message = "岗位编码不能为空")
                @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "岗位编码格式不合法")
                String code,
        @NotBlank(message = "岗位名称不能为空")
                @Size(max = 64, message = "岗位名称不能超过 64 个字符")
                String name,
        @Positive(message = "职级必须为正整数") Integer level,
        @Size(max = 512, message = "描述不能超过 512 个字符") String description) {
}
