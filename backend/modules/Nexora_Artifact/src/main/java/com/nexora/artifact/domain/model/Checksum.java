package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * sha256 校验和（值对象，{@code 02} §四）。
 *
 * <h2>⚠️ 大写会被**归一化**为小写，不是拒绝</h2>
 * <p>`SHA256` 的大写形式与它的小写形式是**同一件事** —— 拒绝只会让用户困惑。
 * （⚠️ 与 M15 的 `VersionLabel` 刻意不同：那里 `1.0.0-rc1` 与 `1.0.0-RC1`
 * 是**两个版本号**，大小写有意义。）
 *
 * @param value 64 位小写 hex
 */
public record Checksum(String value) {

    /** 形状（与库层 {@code ck_artifact_sha256} 同源）。 */
    private static final Pattern SHAPE = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * 构造（归一化 + 校验）。
     *
     * @param value 原始值
     */
    public Checksum {
        if (value != null) {
            value = value.trim().toLowerCase(Locale.ROOT);
        }
        if (value == null || !SHAPE.matcher(value).matches()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_CHECKSUM_INVALID,
                    "校验和必须是 64 位十六进制（sha256）");
        }
    }

    /**
     * 从原始值构造（归一化大写）。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static Checksum of(String value) {
        return new Checksum(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
