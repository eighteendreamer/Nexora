package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 模型名（{@code 02} §二）。
 *
 * <p>⚠️ **不做模型名白名单**：模型迭代比本项目的发布快得多，
 * 写死白名单等于「每上一个新模型就要发一次版」（`MEMORY.md` 1.12 的边界：例外写进文档划边界）。
 * 能校验的只有形状：非空、无空白、长度 ≤ 100。
 *
 * @param value 模型名
 */
public record ModelName(String value) {

    /** 长度上限（与库层 {@code VARCHAR(100)} 一致）。 */
    public static final int MAX_LENGTH = 100;

    /**
     * 构造（校验）。
     *
     * @param value 模型名
     */
    public ModelName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型名不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型名最长 " + MAX_LENGTH + " 字符");
        }
        if (trimmed.chars().anyMatch(Character::isWhitespace)) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型名不能含空白字符：" + trimmed);
        }
        value = trimmed;
    }

    /**
     * 构造。
     *
     * @param value 模型名
     * @return 值对象
     */
    public static ModelName of(String value) {
        return new ModelName(value);
    }
}
