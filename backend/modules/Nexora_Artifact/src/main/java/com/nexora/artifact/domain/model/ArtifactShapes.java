package com.nexora.artifact.domain.model;

import com.nexora.artifact.domain.ArtifactErrorCode;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraError;
import com.nexora.core.common.exception.NexoraException;

/**
 * M16 值对象的**共用形状**（package-private —— 模块内的「形状的家」，{@code MEMORY.md} 1.8①）。
 *
 * <p>为什么集中在一处：{@code RepositoryName}（仓库名）与 M15 的环境名 / 目标名是**同一形状**，
 * 但**错误码不同**（本模块用自己的 `ARTIFACT_NAME_INVALID`）——
 * 因此 {@code error} 是**参数**，不是写死在这里的常量（`MEMORY.md` 1.8②）。
 */
final class ArtifactShapes {

    /** 显示名上限（与库层 `varchar(64)` 同宽）。 */
    static final int MAX_NAME_LENGTH = 64;

    /** 版本号上限（与库层 `varchar(64)` 同宽）。 */
    static final int MAX_VERSION_LENGTH = 64;

    private ArtifactShapes() {
    }

    /**
     * 显示名（仓库名）：非空、trim、≤ 64、无控制字符。
     *
     * <p>⚠️ **返回 trim 后的值**：库层 CHECK 有 `btrim(name) = name`（规范形态）——
     * 不 trim 会让带空格的名称在落库时被拒，而用户看到的是 400「名称不合法」。
     *
     * @param value 原始值
     * @param field 字段名（进消息）
     * @param error 调用方的错误码
     * @return trim 后的值
     */
    static String requireDisplayName(String value, String field, NexoraError error) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(error, field + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new NexoraException(
                    error, field + "不能超过 " + MAX_NAME_LENGTH + " 个字符，实际：" + trimmed.length());
        }
        for (int index = 0; index < trimmed.length(); index++) {
            char ch = trimmed.charAt(index);
            if (ch < 0x20 || ch == 0x7F) {
                throw new NexoraException(error, field + "不得包含控制字符");
            }
        }
        return trimmed;
    }

    /**
     * 非空且无空白（用于 OCI 坐标的每一段）。
     *
     * @param value 原始值
     * @param field 字段名（进消息）
     * @return 值本身（**不 trim** —— 坐标里的空格是错的，应该报错而不是被悄悄修好）
     */
    static String requireNoWhitespace(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_OCI_COORDINATE_INVALID, field + "不能为空");
        }
        for (int index = 0; index < value.length(); index++) {
            if (Character.isWhitespace(value.charAt(index))) {
                throw new NexoraException(
                        ArtifactErrorCode.ARTIFACT_OCI_COORDINATE_INVALID, field + "不得包含空白字符");
            }
        }
        if (value.contains("..")) {
            throw new NexoraException(
                    ArtifactErrorCode.ARTIFACT_OCI_COORDINATE_INVALID, field + "不得包含 `..`");
        }
        return value;
    }

    /**
     * 通用 400（本模块的字段长度 / 形状错误里没有专属码的那些）。
     *
     * @param message 消息
     * @return 异常
     */
    static NexoraException badRequest(String message) {
        return new NexoraException(ErrorCode.BAD_REQUEST, message);
    }
}
