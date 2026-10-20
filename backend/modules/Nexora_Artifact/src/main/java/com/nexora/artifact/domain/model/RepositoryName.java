package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;

/**
 * 制品仓库名（值对象，{@code 02} §四）。
 *
 * <p>规则：1–64 字符、trim 后非空、无控制字符 —— 与库层
 * {@code ck_artifact_repo_name_shape}（含 `btrim(name) = name`）同源。
 *
 * @param value 名称（已 trim）
 */
public record RepositoryName(String value) {

    /**
     * 构造（校验形状）。
     *
     * @param value 原始值
     */
    public RepositoryName {
        value = ArtifactShapes.requireDisplayName(
                value, "仓库名称", ArtifactErrorCode.ARTIFACT_NAME_INVALID);
    }

    /**
     * 从原始值构造。
     *
     * @param value 原始值
     * @return 值对象
     */
    public static RepositoryName of(String value) {
        return new RepositoryName(value);
    }

    @Override
    public String toString() {
        return value;
    }
}
