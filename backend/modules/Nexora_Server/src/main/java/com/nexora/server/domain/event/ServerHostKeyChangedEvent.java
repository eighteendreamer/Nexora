package com.nexora.server.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 主机密钥变更被确认事件（<strong>安全事件</strong>）。
 *
 * <p>预期订阅方：M20 Notification（安全告警）—— 与
 * {@link ServerCommandDeniedEvent} 同级：两者都是「有人做了一件需要被看见的事」。
 * <strong>当前无订阅方</strong>。
 *
 * <h2>⚠️ 本事件是「<u>被确认</u>」，不是「被观察到」</h2>
 * <p>链路是：
 * <ol>
 *   <li>心跳观察到指纹与记录的不同 → <strong>拒绝连接</strong>、
 *       标记 {@code OFFLINE}、<strong>不改指纹</strong>、发<strong>本事件以外的</strong>告警
 *       （见 {@code 02-domain-model.md} §4.4）；</li>
 *   <li>用户核对后<strong>显式确认</strong> → 改指纹 → <strong>发本事件</strong>。</li>
 * </ol>
 *
 * <p><strong>为什么这两步不能合并</strong>：
 * 「自动接受变更」与「不校验」是<strong>等价的</strong> ——
 * MITM 只要在第二次连接时冒充即可。
 * TOFU 的价值<strong>全部</strong>在「变更时拒绝」这一条上。
 * 因此本事件只应在<strong>人工确认之后</strong>发出。
 *
 * <h2>⚠️ 载荷含指纹（与凭据事件不同）</h2>
 * <p>{@link ServerCredentialRotatedEvent} <strong>刻意不含</strong>指纹，
 * 而本事件<strong>含</strong>。理由：
 * <ul>
 *   <li>主机密钥指纹是<strong>公开信息</strong>（任何能连到该机器的人都能拿到）；</li>
 *   <li>而订阅方（安全告警）<strong>需要它</strong>才能说清「变成了什么」——
 *       不含指纹的告警等于「某台机器的主机密钥变了，但我不告诉你变成什么」。</li>
 * </ul>
 * <p><strong>判据：载荷是否含某个字段，取决于「订阅方用它能不能做出更好的判断」，
 * 而不是「它是不是敏感值」的机械规则。</strong>
 *
 * @param tenantId        租户标识
 * @param serverId        服务器标识
 * @param name            服务器名称
 * @param oldAlgorithm    原算法，可能为 {@code null}（首次连接就没有变更可言）
 * @param oldFingerprint  原指纹，可能为 {@code null}
 * @param newAlgorithm    新算法
 * @param newFingerprint  新指纹
 * @param reason          用户填写的变更原因
 * @param confirmedBy     确认人
 * @param occurredAt      发生时间
 */
public record ServerHostKeyChangedEvent(
        long tenantId,
        long serverId,
        String name,
        String oldAlgorithm,
        String oldFingerprint,
        String newAlgorithm,
        String newFingerprint,
        String reason,
        String confirmedBy,
        Instant occurredAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * <p>⚠️ {@code oldAlgorithm} / {@code oldFingerprint} <strong>允许为 {@code null}</strong>：
     * 「首次记录指纹」也是一种「从无到有」的变更。
     *
     * @param tenantId       租户标识
     * @param serverId       服务器标识
     * @param name           名称
     * @param oldAlgorithm   原算法
     * @param oldFingerprint 原指纹
     * @param newAlgorithm   新算法
     * @param newFingerprint 新指纹
     * @param reason         变更原因
     * @param confirmedBy    确认人
     * @param occurredAt     发生时间
     */
    public ServerHostKeyChangedEvent {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(newAlgorithm, "newAlgorithm");
        Objects.requireNonNull(newFingerprint, "newFingerprint");
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(confirmedBy, "confirmedBy");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }

    /**
     * 构造。
     *
     * @param tenantId       租户标识
     * @param serverId       服务器标识
     * @param name           名称
     * @param oldAlgorithm   原算法，可为 {@code null}
     * @param oldFingerprint 原指纹，可为 {@code null}
     * @param newAlgorithm   新算法
     * @param newFingerprint 新指纹
     * @param reason         变更原因
     * @param confirmedBy    确认人
     * @return 事件
     */
    public static ServerHostKeyChangedEvent of(
            long tenantId, long serverId, String name,
            String oldAlgorithm, String oldFingerprint,
            String newAlgorithm, String newFingerprint,
            String reason, String confirmedBy) {
        return new ServerHostKeyChangedEvent(
                tenantId, serverId, name, oldAlgorithm, oldFingerprint,
                newAlgorithm, newFingerprint, reason, confirmedBy, Instant.now());
    }

    /**
     * 是否是「首次记录」（而不是「变更」）。
     *
     * @return {@code true} 表示原指纹为空
     */
    public boolean isFirstObservation() {
        return oldFingerprint == null;
    }
}
