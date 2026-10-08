package com.nexora.storage.api;

import java.time.Instant;

/**
 * 对象的只读快照（{@code api} 的对外读契约）。
 *
 * <h2>⚠️ 它<u>不含</u>预签名 URL</h2>
 * <p>URL 是<strong>凭据</strong>（{@code 01-module-design} D8）。
 * 跨模块给「能做某件事的能力」，而不是给「做那件事的原料」——
 * 消费方要下载时<strong>自己调本模块的端点</strong>（那会过一次权限检查）。
 *
 * <h2>⚠️ 字段一律用裸类型</h2>
 * <p>不用 {@code ObjectKey} / {@code ObjectSize} 等值对象 ——
 * 它们是 M19 的内部实现，且单值 record 经 Jackson 会输出 {@code {"value":"…"}}
 * （{@code MEMORY.md} 5.6）。**改值对象不应影响消费方。**
 *
 * @param key         对象键
 * @param status      状态（{@code PENDING} / {@code READY} / {@code FAILED} / {@code DELETED}）
 * @param size        核实到的真实大小；未核实时为 {@code null}
 * @param etag        核实到的 ETag；未核实时为 {@code null}
 * @param contentType MIME 类型，可为 {@code null}
 * @param verifiedAt  核实时刻；未核实时为 {@code null}
 * @param expiresAt   到期时刻，可为 {@code null}
 */
public record StorageObjectSnapshot(
        String key,
        String status,
        Long size,
        String etag,
        String contentType,
        Instant verifiedAt,
        Instant expiresAt) {

    /**
     * 是否已核实（字节确实在）。
     *
     * <p>⚠️ 单独提供这个方法（而不是让消费方读 {@code status} 再比较）是为了让
     * 「什么算已核实」这个判断<strong>只有一处实现</strong>。
     *
     * @return {@code true} 仅当状态是 {@code READY}
     */
    public boolean isReady() {
        return "READY".equals(status);
    }
}
