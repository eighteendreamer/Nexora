package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 插件**声明**的权限（`02` §二）。\n\n * <h2>⚠️⚠️ 声明式，不是运行时边界</h2>\n * <p>{@code 01} D2304：JDK 21 无法沙箱化第三方代码 → 这个值只用于**人工审核与展示**。\n * 形状刻意与平台的 `资源:动作` 同构，这样审核时能直接对照 {@code IamPermissionCatalog}。
 *
 * @param value 声明的权限
 */
public record PluginPermission(String value) {

    /** 与库层 CHECK 同源的正则。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-z][a-z0-9-]*(:[a-z0-9-]+)+$");

    /**
     * 构造（校验）。
     *
     * @param value 声明的权限
     */
    public PluginPermission {
        if (value == null || !PATTERN.matcher(value.trim()).matches()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "声明的权限不合法：" + value);
        }
        value = value.trim();
    }

    /**
     * 构造。
     *
     * @param value 声明的权限
     * @return 值对象
     */
    public static PluginPermission of(String value) {
        return new PluginPermission(value);
    }
}
