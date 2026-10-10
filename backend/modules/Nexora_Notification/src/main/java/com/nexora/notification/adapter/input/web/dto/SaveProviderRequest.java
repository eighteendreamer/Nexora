package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * 新建/更新 Provider 请求（{@code 04-api-contract} 端点 13/14，⚠️ <strong>高危</strong>）。
 *
 * <p>⚠️⚠️ <strong>不接受凭据字段</strong>：{@code credentialRef} 是「密钥管理里的<strong>键名</strong>」，
 * 不是凭据本身。传 {@code password} / {@code secret} / {@code apiKey} 会 400
 * （{@code 02} §四 第 4 条）。
 *
 * @param channel       渠道（⚠️ 更新时**忽略**）
 * @param code          编码（⚠️ 更新时**忽略**）
 * @param config        非敏感配置
 * @param credentialRef 凭据的键名，可为 {@code null}
 * @param confirmed     二次确认（⚠️ 改 Provider 等于**改投递目标**）
 * @param version       客户端持有的版本；{@code null} 表示**新建**
 */
public record SaveProviderRequest(
        @NotBlank(message = "渠道不能为空") String channel,
        String code,
        Map<String, String> config,
        String credentialRef,
        /** ⚠️ 是否启用；{@code null} = **不改**（`04` §六 第 2 条：用停用代替删除）。 */
        Boolean enabled,
        Boolean confirmed,
        Long version) {
}
