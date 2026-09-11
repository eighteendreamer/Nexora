package com.nexora.tenant.adapter.input.web.dto;

/**
 * 写入租户功能开关请求。
 *
 * @param enabled 是否启用
 * @param config  附加配置，可为空
 */
public record PutFeatureRequest(boolean enabled, String config) {
}
