package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.Size;

/**
 * 修改角色请求。编码与作用域不可修改。
 *
 * @param name        角色名称，可空表示不修改
 * @param description 描述，可空表示不修改
 */
public record UpdateRoleRequest(
        @Size(max = 32, message = "角色名称不能超过 32 个字符") String name,
        @Size(max = 512, message = "描述不能超过 512 个字符") String description) {
}
