package com.nexora.notification.application.command;

import com.nexora.notification.domain.model.NotificationChannel;
import java.util.Map;

/**
 * 新建/更新 Provider 的命令（{@code 04-api-contract} 端点 13/14，⚠️ <strong>高危</strong>）。
 *
 * <h2>⚠️⚠️ 凭据：{@code secret} 是<u>明文口令</u>，只在这一次调用里存在</h2>
 * <p>2026-10-31（O-49）之前本命令只有 {@code credentialRef}（「密钥管理里的键名」），
 * 而平台<strong>没有</strong>那个存储 ⇒ 真实渠道的投递从交付起就发不出去。
 * 现在口令由调用方以明文传入，服务层<strong>立刻</strong>用 {@code SecretCipher}
 * 加密后写 {@code encrypted_secret}，明文<strong>不落库、不进日志、不进审计</strong>。
 *
 * <p>⚠️ {@code config} 里仍然<strong>不得</strong>出现 {@code password} / {@code secret} /
 * {@code apiKey} / {@code api_key} / {@code token} 键（{@code 02} §四 第 4 条，
 * 库层 {@code ck_notification_provider_config_no_secret} 兜底）——
 * 凭据的唯一入口是 {@link #secret}，它有自己的加密列。
 *
 * @param channel       渠道（⚠️ 更新时**忽略** —— 它是身份的一部分）
 * @param code          编码（⚠️ 更新时**忽略**）
 * @param config        非敏感配置
 * @param credentialRef ⚠️ <strong>已废弃</strong>（O-49）：仍接受但只写库留痕，
 *                      不再参与「可用」判定。新代码用 {@link #secret}
 * @param enabled       ⚠️ 是否启用；{@code null} = **不改**（PATCH 语义）。
 *                      它承载 {@code 04} §六 第 2 条的「用 {@code enabled = false} 停用」——
 *                      本模块**不提供** {@code DELETE}（删除会让历史投递行的
 *                      {@code provider_code} 悬空）。⚠️ 新建时忽略（新 Provider 恒为启用）
 * @param confirmed     二次确认（⚠️ 改 Provider 等于<strong>改投递目标</strong>）
 * @param version       客户端持有的版本；{@code null} 表示**新建**
 * @param secret        明文口令；{@code null} = <strong>不改</strong>（不是清空），
 *                      空串 = <strong>清空</strong>。⚠️ 与 {@code credentialRef} 同一套
 *                      PATCH 语义：响应里不回显它，所以调用方拿不到值、也就构造不出
 *                      「把它带上」的 PATCH —— 若实现成「缺失 = 清空」，
 *                      「改个端口」就会静默清掉凭据
 */
public record SaveProviderCommand(
        NotificationChannel channel,
        String code,
        Map<String, String> config,
        String credentialRef,
        Boolean enabled,
        Boolean confirmed,
        Long version,
        String secret) {
}
