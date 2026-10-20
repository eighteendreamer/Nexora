package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 制品大小（值对象，{@code 02} §四）。
 *
 * <p>规则：`0 ≤ n ≤ 上限`。⚠️ 上限的**硬值是常量**（库层 `ck_artifact_size` 的 2 GiB），
 * 配置只能**收紧**（{@code MEMORY.md} 4.16）。
 *
 * <p>⚠️ `OCI` 制品的 `sizeBytes` 可以是 `0`（坐标不带大小）——
 * 因此 `0` 是**合法值**，不是「没填」。页面显示 `—` 是**展示层**的判断（`07` §3.2）。
 *
 * @param value 字节数
 */
public record SizeBytes(long value) {

    /** 硬上限（2 GiB —— 与库层 CHECK 同值）。 */
    public static final long HARD_MAX = 2147483648L;

    /**
     * 构造（校验范围）。
     *
     * @param value 字节数
     */
    public SizeBytes {
        if (value < 0 || value > HARD_MAX) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_SIZE_INVALID,
                    "文件大小必须在 0 到 " + HARD_MAX + " 字节之间，实际：" + value);
        }
    }

    /**
     * 从原始值构造（空 → `0`）。
     *
     * @param value 原始值（可空 —— OCI 可以不报大小）
     * @return 值对象
     */
    public static SizeBytes of(Long value) {
        return new SizeBytes(value == null ? 0L : value);
    }

    /**
     * 与配置上限比较（**只收紧**）。
     *
     * @param configuredMax 配置的单文件上限
     * @throws NexoraException 超过配置上限
     */
    public void requireWithin(long configuredMax) {
        long effective = configuredMax <= 0 ? HARD_MAX : Math.min(configuredMax, HARD_MAX);
        if (value > effective) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_SIZE_INVALID,
                    "文件大小超过上限 " + effective + " 字节，实际：" + value);
        }
    }
}
