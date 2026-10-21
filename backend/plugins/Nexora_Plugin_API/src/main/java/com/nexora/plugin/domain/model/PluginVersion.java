package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 插件版本（`02` §二）。\n\n * <h2>⚠️ 只校验**形状**，不比较大小</h2>\n * <p>v1 不做「谁更新」的判断（D2306：不做版本求解）。\n * 形状要求「以数字开头」是为了挡住 {@code v1.0} / {@code latest} 这类**无法比较**的写法。
 *
 * @param value 插件版本
 */
public record PluginVersion(String value) {

    /** 与库层 CHECK 同源的正则。 */
    private static final Pattern PATTERN = Pattern.compile("^[0-9]+(\\.[0-9]+){0,3}([-+][A-Za-z0-9.]+)?$");

    /**
     * 构造（校验）。
     *
     * @param value 插件版本
     */
    public PluginVersion {
        if (value == null || !PATTERN.matcher(value.trim()).matches()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "插件版本不合法：" + value);
        }
        value = value.trim();
    }

    /**
     * 构造。
     *
     * @param value 插件版本
     * @return 值对象
     */
    public static PluginVersion of(String value) {
        return new PluginVersion(value);
    }
}
