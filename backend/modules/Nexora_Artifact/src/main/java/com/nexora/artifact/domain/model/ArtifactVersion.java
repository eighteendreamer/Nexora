package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 制品版本（值对象，{@code 02} §四）。
 *
 * <p>规则：`^[A-Za-z0-9._+-]{1,64}$` —— 与库层 {@code ck_artifact_version_shape} 逐字相同。
 *
 * <h2>⚠️ 为什么限这么死</h2>
 * <p>它会进 URL、命令行（`docker pull …:1.2.3`）与 M15 的 `artifactRef`。
 * 允许空格 / 引号 / `;` 就等于允许「用版本号写命令」（与 M15 的 `VersionLabel` 同一判据）。
 *
 * <h2>⚠️ 不做「语义化版本」比较</h2>
 * <p>`1.10` vs `1.9` 的比较是另一个坑（`00` §五 #4）—— v1 按 `created_at` 倒序展示。
 *
 * @param value 版本号
 */
public record ArtifactVersion(String value) {

    /** 形状（与库层 CHECK 同源）。 */
    private static final Pattern SHAPE = Pattern.compile("^[A-Za-z0-9._+-]{1,64}$");

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public ArtifactVersion {
        if (value == null || !SHAPE.matcher(value).matches()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_VERSION_INVALID,
                    "版本号只允许字母 / 数字 / `.` `_` `+` `-`，且不超过 64 个字符");
        }
    }

    /**
     * 从原始值构造。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static ArtifactVersion of(String value) {
        return new ArtifactVersion(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
