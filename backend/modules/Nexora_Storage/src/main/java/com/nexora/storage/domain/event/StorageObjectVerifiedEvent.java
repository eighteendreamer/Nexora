package com.nexora.storage.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 对象核实通过事件（{@code 06-event-contract.md} §3.1）。
 *
 * <p>预期订阅方：<strong>M07 / M08 / M09</strong>（<strong>建议</strong>，非契约）——
 * 它们据此把附件的 {@code uploadStatus} 置为 {@code READY}。
 *
 * <h2>⚠️ 只在「核实」那一刻发，<u>不</u>在分片上传完成时发</h2>
 * <p>因为<strong>「字节真的在」只有核实才知道</strong>，分片传完 ≠ 对象完整
 * （{@code 06-event-contract} §2.1）。
 *
 * <h2>⚠️ {@code key} 是裸 {@code String}，不是 {@code ObjectKey} 值对象</h2>
 * <p>单值 record 经 Jackson 会输出 {@code {"value":"…"}}（{@code MEMORY.md} 5.6），
 * 而订阅方要的是裸字符串。<strong>事件的字段一律用裸类型</strong>（与 M10/M11 一致）。
 *
 * <h2>⚠️ 载荷<u>不含</u>预签名 URL</h2>
 * <p>事件会被<strong>持久化</strong>，而 URL 本身就是凭据
 * （{@code 01-module-design} D8）。
 *
 * @param tenantId    租户标识
 * @param key         对象键（裸字符串）
 * @param size        核实到的真实大小
 * @param etag        核实到的 ETag
 * @param contentType MIME 类型，可为 {@code null}
 * @param verifiedAt  核实时刻（<strong>不是</strong>上传时刻 —— 上传完成时间只有客户端知道，
 *                    而那是<strong>不可信</strong>的）
 */
public record StorageObjectVerifiedEvent(
        long tenantId,
        String key,
        long size,
        String etag,
        String contentType,
        Instant verifiedAt) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param tenantId    租户标识
     * @param key         对象键
     * @param size        真实大小
     * @param etag        ETag
     * @param contentType MIME 类型，可为 {@code null}
     * @param verifiedAt  核实时刻
     */
    public StorageObjectVerifiedEvent {
        Objects.requireNonNull(key, "对象键不可为空");
        Objects.requireNonNull(etag, "ETag 不可为空");
        Objects.requireNonNull(verifiedAt, "核实时刻不可为空");
    }

    /**
     * 构造事件。
     *
     * @param tenantId    租户标识
     * @param key         对象键
     * @param size        真实大小
     * @param etag        ETag
     * @param contentType MIME 类型，可为 {@code null}
     * @param verifiedAt  核实时刻
     * @return 事件
     */
    public static StorageObjectVerifiedEvent of(
            long tenantId, String key, long size, String etag, String contentType, Instant verifiedAt) {
        return new StorageObjectVerifiedEvent(tenantId, key, size, etag, contentType, verifiedAt);
    }
}
