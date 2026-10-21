package com.nexora.plugin.domain.model;

import com.nexora.plugin.domain.PluginErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 插件**契约**版本（`01` D2309 —— v1 只有 {@link #V1}）。
 *
 * <h2>⚠️ 这是「扩展点契约」的版本，不是插件的业务版本</h2>
 * <p>加 {@code V2} 意味着「扩展点契约变了」—— 那时必须同时改
 * {@code 02} / {@code 04} / {@code 01} 与库层 {@code ck_plugin_registration_api}。
 * → 用枚举而不是字符串，加值时**编译期**就有提醒（库层是第二道）。
 */
public enum PluginApiVersion {

    /** 契约版本 1。 */
    V1("1");

    private final String wireValue;

    PluginApiVersion(String wireValue) {
        this.wireValue = wireValue;
    }

    /**
     * 对外字符串（请求/响应里用它）。
     *
     * @return 如 {@code "1"}
     */
    public String wireValue() {
        return wireValue;
    }

    /**
     * 解析。
     *
     * @param raw 原始值
     * @return 枚举
     * @throws NexoraException 不在支持集合（400）
     */
    public static PluginApiVersion parse(String raw) {
        for (PluginApiVersion version : values()) {
            if (version.wireValue.equals(raw)) {
                return version;
            }
        }
        throw new NexoraException(
                PluginErrorCode.PLUGIN_API_VERSION_UNSUPPORTED,
                "不支持的 apiVersion：" + raw + "（当前只支持 " + V1.wireValue + "）");
    }
}
