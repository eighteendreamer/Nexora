package com.nexora.notification.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.Map;

/**
 * 新建/更新 Provider 请求（{@code 04-api-contract} 端点 13/14，⚠️ <strong>高危</strong>）。
 *
 * <p>⚠️⚠️ <strong>{@code config} 里不接受凭据键</strong>：传 {@code password} / {@code secret} /
 * {@code apiKey} / {@code api_key} / {@code token} 会 400（{@code 02} §四 第 4 条）。
 * 凭据的唯一入口是本记录的 {@link #secret}（明文，写后不回显）。
 *
 * @param channel       渠道（⚠️ 更新时**忽略**）
 * @param code          编码（⚠️ 更新时**忽略**）
 * @param config        非敏感配置
 * @param credentialRef ⚠️ <strong>已废弃</strong>（O-49，2026-10-31）：仅为兼容旧客户端保留，
 *                      不再参与「可用」判定。请改用 {@link #secret}
 * @param confirmed     二次确认（⚠️ 改 Provider 等于**改投递目标**）
 * @param version       客户端持有的版本；{@code null} 表示**新建**
 * @param secret        明文口令；{@code null} = **不改**，空串 = **清空**。
 *                      ⚠️ 响应里<strong>永不回显</strong>（只回 {@code hasSecret}）
 */
public record SaveProviderRequest(
        @NotBlank(message = "渠道不能为空") String channel,
        String code,
        Map<String, String> config,
        String credentialRef,
        /** ⚠️ 是否启用；{@code null} = **不改**（`04` §六 第 2 条：用停用代替删除）。 */
        Boolean enabled,
        Boolean confirmed,
        Long version,
        String secret) {
}
