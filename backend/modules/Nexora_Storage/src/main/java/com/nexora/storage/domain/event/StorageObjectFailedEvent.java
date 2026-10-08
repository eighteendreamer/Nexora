package com.nexora.storage.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 对象核实失败事件（{@code 06-event-contract.md} §3.2）。
 *
 * <p>预期订阅方：<strong>M07 / M08 / M09</strong>（<strong>建议</strong>）——
 * 据此把附件的 {@code uploadStatus} 置为 {@code FAILED}。
 *
 * <h2>⚠️ 语义是「服务端 {@code stat()} 发现存储里没有字节」</h2>
 * <p><strong>不是</strong>「客户端说失败了」——
 * 客户端说什么是<strong>不可信</strong>的（{@code 01-module-design} D4）。
 *
 * <h2>⚠️ {@code reason} 是<u>分类</u>，不是原始报错</h2>
 * <p>原始报错可能含端点、凭据线索；而订阅方需要知道的只是
 * <strong>「该重试还是该放弃」</strong>。
 *
 * @param tenantId  租户标识
 * @param key       对象键
 * @param reason    失败分类（见 {@link #REASON_ABSENT} / {@link #REASON_MISMATCH}）
 * @param failedAt  失败时刻（<strong>发布时刻</strong> —— 库里没有失败时刻这一列，
 *                  见 {@code 03-database-design} §3.1）
 */
public record StorageObjectFailedEvent(
        long tenantId,
        String key,
        String reason,
        Instant failedAt) {

    /** 存储里没有这个对象的字节（{@code stat()} 返回空）。 */
    public static final String REASON_ABSENT = "ABSENT";

    /**
     * 对象存在，但大小与申报值差得离谱。
     *
     * <p>⚠️ <strong>本分类<u>不</u>改变状态</strong>（仍为 {@code READY}）——
     * 它只进审计。理由：{@code declaredSize} 是<strong>客户端申报的</strong>，
     * 本来就<strong>不用于校验真实性</strong>；按它判失败会让
     * <strong>一个报错大小的客户端导致合法上传全部失败</strong>
     * （{@code 06-event-contract} §3.2）。
     */
    public static final String REASON_MISMATCH = "MISMATCH";

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId 租户标识
     * @param key      对象键
     * @param reason   失败分类
     * @param failedAt 失败时刻
     */
    public StorageObjectFailedEvent {
        Objects.requireNonNull(key, "对象键不可为空");
        Objects.requireNonNull(reason, "失败分类不可为空");
        Objects.requireNonNull(failedAt, "失败时刻不可为空");
    }

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param key      对象键
     * @param reason   失败分类
     * @param failedAt 失败时刻
     * @return 事件
     */
    public static StorageObjectFailedEvent of(long tenantId, String key, String reason, Instant failedAt) {
        return new StorageObjectFailedEvent(tenantId, key, reason, failedAt);
    }
}
