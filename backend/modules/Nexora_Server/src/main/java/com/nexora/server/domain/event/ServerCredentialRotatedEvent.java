package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 凭据轮换事件（<strong>安全事件</strong>）。
 *
 * <p>预期订阅方：<strong>无</strong>（供 M05 检索）。
 * {@code 06-event-contract.md} §3.2 的<strong>禁令 2</strong>：
 * <strong>载荷不含任何凭据材料。</strong>
 *
 * <h2>⚠️ 为什么连 {@code fingerprint} 都不含</h2>
 * <p>指纹<strong>不是秘密</strong>（它是公钥的哈希）—— 但事件会被 M05 落审计，
 * 而<strong>审计的检索与导出面比凭据表更广</strong>。
 * <strong>能不放进审计的就不放。</strong>
 *
 * <p>判据：<em>事件载荷的暴露面 = 所有订阅方 + 审计表。凭据相关的字段从严。</em>
 *
 * @param tenantId       租户标识
 * @param credentialId   凭据标识
 * @param credentialName 凭据名称
 * @param credentialType 类型
 * @param rotationNo     轮换后的次数
 * @param keyVersion     主密钥版本（<strong>版本号不是密钥材料</strong>）
 * @param occurredAt     发生时间
 */
public record ServerCredentialRotatedEvent(
        long tenantId,
        long credentialId,
        String credentialName,
        String credentialType,
        int rotationNo,
        String keyVersion,
        Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId       租户标识
     * @param credentialId   凭据标识
     * @param credentialName 名称
     * @param credentialType 类型
     * @param rotationNo     轮换次数
     * @param keyVersion     主密钥版本
     * @param occurredAt     发生时间
     */
    public ServerCredentialRotatedEvent {
        Objects.requireNonNull(credentialName, "credentialName");
        Objects.requireNonNull(credentialType, "credentialType");
        Objects.requireNonNull(keyVersion, "keyVersion");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId       租户标识
     * @param credentialId   凭据标识
     * @param credentialName 名称
     * @param credentialType 类型
     * @param rotationNo     轮换次数
     * @param keyVersion     主密钥版本
     * @return 事件
     */
    public static ServerCredentialRotatedEvent of(
            long tenantId, long credentialId, String credentialName,
            String credentialType, int rotationNo, String keyVersion) {
        return new ServerCredentialRotatedEvent(
                tenantId, credentialId, credentialName, credentialType,
                rotationNo, keyVersion, Instant.now());
    }
}
