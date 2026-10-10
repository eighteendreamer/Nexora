package com.nexora.notification.application.command;

import com.nexora.notification.domain.model.NotificationChannel;
import java.util.Map;

/**
 * 新建/更新 Provider 的命令（{@code 04-api-contract} 端点 13/14，⚠️ <strong>高危</strong>）。
 *
 * <p>⚠️⚠️ <strong>不含凭据字段</strong>：只有 {@code credentialRef}（密钥管理里的<strong>键名</strong>）。
 * 接口传 {@code password} / {@code secret} / {@code apiKey} 一律 400
 * （{@code 02} §四 第 4 条）。
 *
 * @param channel       渠道（⚠️ 更新时**忽略** —— 它是身份的一部分）
 * @param code          编码（⚠️ 更新时**忽略**）
 * @param config        非敏感配置
 * @param credentialRef 凭据的键名，可为 {@code null}
 * @param enabled       ⚠️ 是否启用；{@code null} = **不改**（PATCH 语义）。
 *                      它承载 {@code 04} §六 第 2 条的「用 {@code enabled = false} 停用」——
 *                      本模块**不提供** {@code DELETE}（删除会让历史投递行的
 *                      {@code provider_code} 悬空）。⚠️ 新建时忽略（新 Provider 恒为启用）
 * @param confirmed     二次确认（⚠️ 改 Provider 等于<strong>改投递目标</strong>）
 * @param version       客户端持有的版本；{@code null} 表示**新建**
 */
public record SaveProviderCommand(
        NotificationChannel channel,
        String code,
        Map<String, String> config,
        String credentialRef,
        Boolean enabled,
        Boolean confirmed,
        Long version) {
}
