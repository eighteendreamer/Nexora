package com.nexora.storage.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.storage.domain.StorageErrorCode;

/**
 * 对象大小（字节）（{@code 02-domain-model.md} §四）。
 *
 * <p>库层同源：{@code ck_storage_object_size_range} / {@code ck_storage_object_declared_range}。
 *
 * <p>⚠️ 上界与 provider 一致：<strong>S3 单对象上限 5 GiB</strong>。
 * 写死在这里而不是做成配置项 —— 它是<strong>协议约束</strong>，不是业务参数。
 *
 * @param bytes 字节数
 */
public record ObjectSize(long bytes) {

    /** 单次 PUT 的上限；超过它必须走分片（{@code 01-module-design} D6）。 */
    public static final long MULTIPART_THRESHOLD = 8L * 1024 * 1024;

    /** 分片大小（固定 8 MiB，**不做自适应**）。 */
    public static final long PART_SIZE = 8L * 1024 * 1024;

    /** 上界：5 GiB（S3 单对象上限）。 */
    public static final long MAX_BYTES = 5L * 1024 * 1024 * 1024;

    /**
     * 构造并校验。
     *
     * @param bytes 字节数，1 – 5 GiB
     * @throws NexoraException 超出范围
     */
    public ObjectSize {
        if (bytes <= 0) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_SIZE_OUT_OF_RANGE, "对象大小必须为正数，实际：" + bytes);
        }
        if (bytes > MAX_BYTES) {
            throw new NexoraException(
                    StorageErrorCode.STORAGE_SIZE_OUT_OF_RANGE,
                    "对象大小不能超过 5 GiB，实际：" + bytes);
        }
    }

    /**
     * 从可空值构造。
     *
     * <p>⚠️ 这是<strong>唯一的「缺省」入口</strong> ——
     * {@code null} 表示「还不知道」（例如 {@code PENDING} 时的真实大小）。
     *
     * @param bytes 字节数，可为 {@code null}
     * @return 值对象，或 {@code null}
     */
    public static ObjectSize orNull(Long bytes) {
        return bytes == null ? null : new ObjectSize(bytes);
    }

    /**
     * 是否需要走分片上传。
     *
     * <p>⚠️ 判据是 {@code > MULTIPART_THRESHOLD}（严格大于）——
     * 与库层 {@code ck_storage_object_multipart_shape} 的
     * {@code declared_size > 8388608} <strong>方向一致</strong>。
     *
     * @return 超过 8 MiB 时为 {@code true}
     */
    public boolean requiresMultipart() {
        return bytes > MULTIPART_THRESHOLD;
    }

    /**
     * 分片数（向上取整）。
     *
     * @return 分片数；不需要分片时为 1
     */
    public int partCount() {
        if (!requiresMultipart()) {
            return 1;
        }
        return (int) ((bytes + PART_SIZE - 1) / PART_SIZE);
    }
}
