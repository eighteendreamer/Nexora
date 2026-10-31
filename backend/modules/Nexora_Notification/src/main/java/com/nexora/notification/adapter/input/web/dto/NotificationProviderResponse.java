package com.nexora.notification.adapter.input.web.dto;

import com.nexora.notification.domain.model.NotificationProvider;
import java.time.Instant;
import java.util.Map;

/**
 * Provider 视图（{@code 04-api-contract} §2.5）。
 *
 * <h2>⚠️⚠️ 只回显「凭据<u>是否存在</u>」，<u>不回显它的值</u></h2>
 * <p>2026-10-31（O-49）起凭据是<strong>加密存库的口令</strong>（{@code encrypted_secret}），
 * 响应只给 {@code hasSecret}。⚠️ 连掩码都不给 —— 掩码泄露长度与前缀，
 * 且会诱导「回显式编辑」（把掩码当值提交 → 覆盖真口令）。
 * <p>⚠️ {@code hasCredentialRef} 是<strong>已废弃</strong>的旧字段（指向不存在的密钥管理），
 * 仅为兼容旧客户端保留；新界面用 {@code hasSecret}。
 *
 * @param id               Provider 标识
 * @param channel          渠道
 * @param code             编码
 * @param config           非敏感配置
 * @param hasCredentialRef ⚠️ 已废弃（O-49）：是否配了「密钥引用键名」
 * @param hasSecret        ⚠️ 是否已配置凭据（**不给出它的值**）
 * @param enabled          是否启用
 * @param version          乐观锁版本
 * @param createdAt        创建时刻
 * @param updatedAt        更新时刻
 */
public record NotificationProviderResponse(
        long id,
        String channel,
        String code,
        Map<String, String> config,
        boolean hasCredentialRef,
        boolean hasSecret,
        boolean enabled,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由聚合构造。
     *
     * @param provider Provider
     * @return 视图
     */
    public static NotificationProviderResponse from(NotificationProvider provider) {
        return new NotificationProviderResponse(
                provider.id(),
                provider.channel().name(),
                provider.code(),
                provider.config().settings(),
                provider.config().hasCredentialRef(),
                provider.hasSecret(),
                provider.enabled(),
                provider.version(),
                provider.createdAt(),
                provider.updatedAt());
    }
}
