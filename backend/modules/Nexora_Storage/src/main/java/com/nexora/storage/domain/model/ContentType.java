package com.nexora.storage.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import java.util.Objects;

/**
 * 对象的 MIME 类型（{@code 02-domain-model.md} §4.2）。
 *
 * <p>库层同源：{@code content_type varchar(255)}。
 *
 * <h2>⚠️⚠️ 只校验长度，<u>不</u>做白名单</h2>
 * <p><strong>决策</strong>：任意取值都合法，只要 ≤ 255。
 *
 * <p><strong>理由</strong>：
 * <ol>
 *   <li>白名单会<strong>误拒合法类型</strong> —— 与 M10 的 {@code NginxServerName}
 *       用白名单误拒 {@code *.example.com} <strong>同形</strong>；</li>
 *   <li>真正要紧的不是「允许哪些类型」，而是「<strong>下载时不让浏览器执行它</strong>」——
 *       那是 {@code Content-Disposition: attachment} 的职责
 *       （{@code 01-module-design} D7），<strong>已经解决</strong>。</li>
 * </ol>
 *
 * <blockquote>
 * ⚠️ <strong>判据：当「拒绝」与「隔离」都能防住同一件事时，选<u>隔离</u></strong> ——
 * 拒绝会误伤，隔离不会。
 * </blockquote>
 *
 * <p>⚠️ 本值对象<strong>允许 {@code null}</strong>（对象存储里 MIME 可以缺省）——
 * 因此它是一个「可空的值对象」，由调用方用 {@code orNull(...)} 构造，
 * 而不是让 {@code record} 的分量可空（那会让「没传」与「传了空串」无法区分）。
 *
 * @param value MIME 类型
 */
public record ContentType(String value) {

    /** 最大长度，与库层 {@code content_type varchar(255)} 一致。 */
    public static final int MAX_LENGTH = 255;

    /**
     * 构造并校验。
     *
     * @param value MIME 类型
     * @throws NexoraException 为空或超过 255 个字符
     */
    public ContentType {
        Objects.requireNonNull(value, "MIME 类型不可为空（要用 orNull 表达缺省）");
        if (value.isBlank()) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_CONTENT_TYPE_TOO_LONG, "MIME 类型不能为空白");
        }
        if (value.length() > MAX_LENGTH) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_CONTENT_TYPE_TOO_LONG,
                    "MIME 类型不能超过 " + MAX_LENGTH + " 个字符，实际：" + value.length());
        }
    }

    /**
     * 从可空值构造。
     *
     * <p>⚠️ 这是<strong>唯一的「缺省」入口</strong> ——
     * 不在构造器里把 {@code null} 当成缺省，因为那会让「显式传空串」被静默当成「没传」。
     *
     * @param value MIME 类型，可为 {@code null}
     * @return 值对象，或 {@code null}
     */
    public static ContentType orNull(String value) {
        return value == null ? null : new ContentType(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
