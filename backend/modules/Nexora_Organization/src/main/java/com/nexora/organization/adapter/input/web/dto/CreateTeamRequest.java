package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建团队请求。
 *
 * @param code        团队编码，企业内唯一
 * @param name        团队名称
 * @param description 描述，可为空
 */
public record CreateTeamRequest(
        @NotBlank(message = "团队编码不能为空")
                @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "团队编码格式不合法")
                String code,
        @NotBlank(message = "团队名称不能为空")
                @Size(max = 64, message = "团队名称不能超过 64 个字符")
                String name,
        @Size(max = 512, message = "描述不能超过 512 个字符") String description) {
}
