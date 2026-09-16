package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建角色请求。
 *
 * @param code        角色编码
 * @param name        角色名称
 * @param scope       作用域：PLATFORM / TENANT / ORGANIZATION
 * @param description 描述，可空
 */
public record CreateRoleRequest(
        @NotBlank(message = "角色编码不能为空")
                @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,31}$", message = "角色编码格式不合法")
                String code,
        @NotBlank(message = "角色名称不能为空") @Size(max = 32, message = "角色名称不能超过 32 个字符")
                String name,
        @NotBlank(message = "作用域不能为空") String scope,
        @Size(max = 512, message = "描述不能超过 512 个字符") String description) {
}
