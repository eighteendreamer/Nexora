package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 扩展点编码（`02` §二）。\n\n * <p>形如 {@code payment.provider}（{@code 领域.角色}）—— 两段各至少 1 个字符。
 *
 * @param value 扩展点编码
 */
public record ExtensionPointCode(String value) {

    /** 与库层 CHECK 同源的正则。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]*\\.[a-z][a-z0-9-]*$");

    /**
     * 构造（校验）。
     *
     * @param value 扩展点编码
     */
    public ExtensionPointCode {
        if (value == null || !PATTERN.matcher(value.trim()).matches()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "扩展点编码不合法：" + value);
        }
        value = value.trim();
    }

    /**
     * 构造。
     *
     * @param value 扩展点编码
     * @return 值对象
     */
    public static ExtensionPointCode of(String value) {
        return new ExtensionPointCode(value);
    }
}
