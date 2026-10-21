package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 插件名称（`02` §二）。
 *
 * @param value 名称（非空、≤ 100）
 */
public record PluginName(String value) {

    /** 长度上限（与库层 {@code VARCHAR(100)} 一致）。 */
    public static final int MAX_LENGTH = 100;

    /**
     * 构造（校验）。
     *
     * @param value 名称
     */
    public PluginName {
        if (value == null || value.isBlank()) {
            throw new NexoraException(PluginErrorCode.PLUGIN_INVALID_METADATA, "插件名称不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA, "插件名称最长 " + MAX_LENGTH + " 字符");
        }
        value = trimmed;
    }

    /**
     * 构造。
     *
     * @param value 名称
     * @return 值对象
     */
    public static PluginName of(String value) {
        return new PluginName(value);
    }
}
