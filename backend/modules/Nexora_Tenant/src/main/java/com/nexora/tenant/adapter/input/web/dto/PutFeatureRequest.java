package com.nexora.tenant.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 写入租户功能开关请求。
 *
 * @param enabled 是否启用。必须显式传值，避免客户端漏传时被静默当作关闭
 * @param config  附加配置，可为空
 */
public record PutFeatureRequest(
        @NotNull(message = "必须显式声明开关状态") Boolean enabled, String config) {
}
