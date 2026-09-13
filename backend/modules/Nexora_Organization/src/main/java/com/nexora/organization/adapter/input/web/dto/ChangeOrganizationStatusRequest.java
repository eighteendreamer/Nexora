package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 变更企业状态请求。
 *
 * @param reason    变更原因，写入审计
 * @param confirmed 是否已二次确认。高危操作必须显式传 {@code true}
 *                  （实施文档 §58）。刻意用装箱类型 + 必填校验：
 *                  缺失时应当报校验错误，而不是被缺省成 {@code false}——
 *                  二次确认的价值就在于必须显式表达
 */
public record ChangeOrganizationStatusRequest(
        @NotBlank(message = "变更原因不能为空") String reason,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}
