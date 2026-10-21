package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 插件作者（`02` §二）。
 *
 * <p>⚠️ 它是**字符串**而不是平台用户 id：插件可能由外部团队提供，
 * 强行关联到平台账号会造出一个「作者已离职但插件还在」的死链（{@code MEMORY.md} 4.14 同族）。
 *
 * @param value 作者（非空、≤ 100）
 */
public record PluginAuthor(String value) {

    /** 长度上限（与库层 {@code VARCHAR(100)} 一致）。 */
    public static final int MAX_LENGTH = 100;

    /**
     * 构造（校验）。
     *
     * @param value 作者
     */
    public PluginAuthor {
        if (value == null || value.isBlank()) {
            throw new NexoraException(PluginErrorCode.PLUGIN_INVALID_METADATA, "插件作者不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA, "插件作者最长 " + MAX_LENGTH + " 字符");
        }
        value = trimmed;
    }

    /**
     * 构造。
     *
     * @param value 作者
     * @return 值对象
     */
    public static PluginAuthor of(String value) {
        return new PluginAuthor(value);
    }
}
