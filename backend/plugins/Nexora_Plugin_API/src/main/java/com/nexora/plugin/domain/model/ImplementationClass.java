package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.regex.Pattern;

/**
 * 实现类的全限定名（`02` §二）。\n\n * <h2>⚠️ 只校验**形状**，不校验它是否实现扩展点</h2>\n * <p>见 `01` D2305：那需要接口可见，而接口在别的模块里。
 *
 * @param value 实现类
 */
public record ImplementationClass(String value) {

    /** 与库层 CHECK 同源的正则。 */
    private static final Pattern PATTERN = Pattern.compile("^[a-zA-Z_$][\\w$]*(\\.[a-zA-Z_$][\\w$]*)+$");

    /**
     * 构造（校验）。
     *
     * @param value 实现类
     */
    public ImplementationClass {
        if (value == null || !PATTERN.matcher(value.trim()).matches()) {
            throw new NexoraException(
                    PluginErrorCode.PLUGIN_INVALID_METADATA,
                    "实现类不合法：" + value);
        }
        value = value.trim();
    }

    /**
     * 构造。
     *
     * @param value 实现类
     * @return 值对象
     */
    public static ImplementationClass of(String value) {
        return new ImplementationClass(value);
    }
}
