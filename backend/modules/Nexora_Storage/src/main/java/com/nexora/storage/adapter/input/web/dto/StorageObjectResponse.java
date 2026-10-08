package com.nexora.storage.adapter.input.web.dto;

import com.nexora.storage.domain.model.StorageObject;
import java.time.Instant;

/**
 * 对象视图（{@code 04-api-contract.md} §3.3 / §3.4）。
 *
 * <h2>⚠️ 它<u>不含</u>预签名 URL</h2>
 * <p>URL 是凭据，只在「预分配」与「下载」两个响应里出现，且<strong>每次都重新签</strong>。
 *
 * <h2>⚠️ {@code size} / {@code etag} / {@code verifiedAt} 在未核实时为 {@code null}</h2>
 * <p>它们<strong>不是 0、也不是空串</strong> —— 「还不知道」与「知道是 0」必须能区分
 * （{@code MEMORY.md} 2.17）。
 *
 * @param id          对象标识
 * @param key         对象键
 * @param status      状态
 * @param size        真实大小；未核实时为 {@code null}
 * @param etag        ETag；未核实时为 {@code null}
 * @param contentType MIME 类型，可为 {@code null}
 * @param createdAt   创建时刻
 * @param verifiedAt  核实时刻；未核实时为 {@code null}
 * @param expiresAt   到期时刻，可为 {@code null}
 * @param version     乐观锁版本
 */
public record StorageObjectResponse(
        long id,
        String key,
        String status,
        Long size,
        String etag,
        String contentType,
        Instant createdAt,
        Instant verifiedAt,
        Instant expiresAt,
        long version) {

    /**
     * 由聚合构造。
     *
     * @param object 对象
     * @return 视图
     */
    public static StorageObjectResponse from(StorageObject object) {
        return new StorageObjectResponse(
                object.id(),
                object.key().value(),
                object.status().name(),
                object.size() == null ? null : object.size().bytes(),
                object.etag() == null ? null : object.etag().value(),
                object.contentType() == null ? null : object.contentType().value(),
                object.createdAt(),
                object.verifiedAt(),
                object.expiresAt(),
                object.version());
    }
}
