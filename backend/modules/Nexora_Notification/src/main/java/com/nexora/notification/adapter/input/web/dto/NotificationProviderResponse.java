package com.nexora.notification.adapter.input.web.dto;

import com.nexora.notification.domain.model.NotificationProvider;
import java.time.Instant;
import java.util.Map;

/**
 * Provider 视图（{@code 04-api-contract} §2.5）。
 *
 * <h2>⚠️⚠️ 只回显「凭据引用<u>是否存在</u>」，<u>不回显它的值</u></h2>
 * <p>{@code credentialRef} 虽然只是个<strong>键名</strong>，但泄露它等于告诉攻击者
 * 「<strong>去哪里取</strong>」—— 而取到的路径一旦被猜到，下一步就是拿凭据
 * （{@code 04} §3.3）。
 *
 * @param id               Provider 标识
 * @param channel          渠道
 * @param code             编码
 * @param config           非敏感配置
 * @param hasCredentialRef ⚠️ 是否已配凭据引用（**不给出它的值**）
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
                provider.enabled(),
                provider.version(),
                provider.createdAt(),
                provider.updatedAt());
    }
}
