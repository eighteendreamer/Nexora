package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 插件标识（`02` §二）。\n\n * <p>⚠️ 正则与库层 {@code ck_plugin_registration_pid} **同源**（`03` §二 闸门 ②）。\n * 领域层可以更严，但**不能更松**。
 *
 * @param value 插件标识
 */
public record PluginId(String value) {

    /** 与库层 CHECK 同源的正则。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,63}$");

    /**
     * 构造（校验）。
     *
     * @param value 插件标识
     */
    public PluginId {
        if (value == null || !PATTERN.matcher(value.trim()).matches()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "插件标识不合法：" + value);
        }
        value = value.trim();
    }

    /**
     * 构造。
     *
     * @param value 插件标识
     * @return 值对象
     */
    public static PluginId of(String value) {
        return new PluginId(value);
    }
}
