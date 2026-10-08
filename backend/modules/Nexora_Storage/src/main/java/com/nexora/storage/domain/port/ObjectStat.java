package com.nexora.storage.domain.port;

import com.nexora.storage.domain.model.ContentType;
import com.nexora.storage.domain.model.ObjectEtag;
import com.nexora.storage.domain.model.ObjectSize;
import java.util.Objects;

/**
 * 对象在 provider 侧的<strong>事实</strong>（{@code stat()} 的返回）。
 *
 * <p>⚠️ 它是「<strong>字节真的在</strong>」的证据来源（{@code 01-module-design} D4）：
 * {@code PENDING → READY} 必须由它驱动，而<strong>不能</strong>听客户端说「传完了」。
 *
 * @param size        真实大小（&gt; 0）
 * @param contentType provider 记录的 MIME 类型，可为 {@code null}
 * @param etag        provider 返回的 ETag
 */
public record ObjectStat(ObjectSize size, ContentType contentType, ObjectEtag etag) {

    /**
     * 紧凑构造器：只做非空断言。
     *
     * @param size        真实大小
     * @param contentType MIME 类型，可为 {@code null}
     * @param etag        ETag
     */
    public ObjectStat {
        Objects.requireNonNull(size, "真实大小不可为空");
        Objects.requireNonNull(etag, "ETag 不可为空");
    }
}
