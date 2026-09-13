package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 移动部门请求（高危）。
 *
 * @param newParentId 新上级部门标识，可为 {@code null} 表示移动到根层级；
 *                    刻意用装箱类型——{@code null} 是有意义的取值（移到根），
 *                    与「未提供」在语义上重合，因此本字段不加 {@code @NotNull}
 * @param reason      移动原因，写入审计
 * @param confirmed   是否已二次确认，必须显式传 {@code true}
 */
public record MoveDepartmentRequest(
        Long newParentId,
        @Size(max = 255, message = "原因不能超过 255 个字符") String reason,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
