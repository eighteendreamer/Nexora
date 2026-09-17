package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 停用模块请求（高危，需二次确认）。
 *
 * <p>对应 {@code 04-api-contract.md} §3。停用会让该模块的<strong>所有写操作</strong>
 * 返回 {@code MODULE_DISABLED}，影响所有租户，因此必须显式确认并留下原因。
 *
 * @param reason    停用原因，会写入审计明细
 * @param confirmed 是否已二次确认
 */
public record DisableModuleRequest(
        @NotBlank(message = "停用原因不能为空")
        @Size(max = 512, message = "停用原因不能超过 512 个字符")
        String reason,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
