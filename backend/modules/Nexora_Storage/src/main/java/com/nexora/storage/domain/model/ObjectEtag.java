package com.nexora.storage.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 对象的 ETag（{@code 02-domain-model.md} §四）。
 *
 * <p>库层同源：{@code ck_storage_object_etag_shape}。
 *
 * <h2>⚠️ 它是「字节真的在」的<u>证据之一</u></h2>
 * <p>核实通过时，{@code READY} 要求 {@code size} / {@code etag} / {@code verifiedAt}
 * <strong>三者齐备</strong>（库层的 {@code ck_storage_object_ready_shape} 是双向等值）。
 * 只记 {@code size} 不够 —— 一个「大小对但内容不对」的对象也该被发现。
 *
 * <h2>⚠️ ETag 的取值很宽</h2>
 * <p>① <strong>含双引号</strong>（{@code "d41d8cd98f00b204e9800998ecf8427e"}）；
 * ② 分片上传的 ETag 带 <strong>{@code -N} 后缀</strong>（{@code "abc…-13"}）；
 * ③ 不同 provider 的长度不同。
 * <p>因此正则<strong>只做「字符集 + 长度」的宽校验</strong>，
 * <strong>不解析它的内部结构</strong> —— 那会随 provider 变化。
 *
 * @param value ETag 原文（含引号）
 */
public record ObjectEtag(String value) {

    /** 最大长度，与库层 {@code etag varchar(64)} 一致。 */
    public static final int MAX_LENGTH = 64;

    /** ⚠️ 必须与 {@code ck_storage_object_etag_shape} 逐字一致。 */
    private static final Pattern FORMAT = Pattern.compile("^[A-Za-z0-9\"-]{1,64}$");

    /**
     * 构造并校验。
     *
     * @param value ETag 原文
     * @throws NexoraException 为空或格式非法
     */
    public ObjectEtag {
        Objects.requireNonNull(value, "ETag 不可为空");
        if (!FORMAT.matcher(value).matches()) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_ETAG_INVALID, "ETag 格式非法：" + value);
        }
    }

    /**
     * 去掉两端的双引号。
     *
     * <p>⚠️ 只在<strong>展示</strong>时用 —— 存进库、参与比较的必须是原文。
     * 去引号后的值<strong>不能</strong>再用来构造 {@code ObjectEtag} 之外的东西。
     *
     * @return 去引号后的值
     */
    public String unquoted() {
        String stripped = value;
        if (stripped.startsWith("\"")) {
            stripped = stripped.substring(1);
        }
        if (stripped.endsWith("\"")) {
            stripped = stripped.substring(0, stripped.length() - 1);
        }
        return stripped;
    }

    @Override
    public String toString() {
        return value;
    }
}
