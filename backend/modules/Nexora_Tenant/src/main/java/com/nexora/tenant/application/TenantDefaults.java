package com.nexora.tenant.application;

import com.nexora.tenant.domain.model.SettingValueType;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 租户级默认值。
 *
 * <p>创建租户时按此写入初始数据；读取时若租户未覆盖，也回退到这里的值
 * （{@code source = CODE}）。两处共用同一份定义，避免默认值出现两个版本。
 *
 * <p>后续 M04 System 交付后，平台级默认值将接管 {@code source = PLATFORM} 这一层，
 * 解析顺序为：租户覆盖 -&gt; 平台默认 -&gt; 代码默认。
 */
public final class TenantDefaults {

    private TenantDefaults() {
    }

    /** 默认配置项：配置键 -> (值, 类型)。 */
    public static final Map<String, SettingDefault> SETTINGS = buildSettings();

    /** 默认开关：开关标识 -> 是否启用。未显式开启的能力一律关闭。 */
    public static final Map<String, Boolean> FEATURES = buildFeatures();

    private static Map<String, SettingDefault> buildSettings() {
        Map<String, SettingDefault> settings = new LinkedHashMap<>();
        settings.put("tenant.profile.timezone", new SettingDefault("Asia/Shanghai", SettingValueType.STRING));
        settings.put("tenant.profile.locale", new SettingDefault("zh-CN", SettingValueType.STRING));
        settings.put(
                "tenant.security.session.timeout",
                new SettingDefault("2592000", SettingValueType.NUMBER));
        return Map.copyOf(settings);
    }

    private static Map<String, Boolean> buildFeatures() {
        Map<String, Boolean> features = new LinkedHashMap<>();
        features.put("server-terminal", Boolean.FALSE);
        features.put("server-command", Boolean.FALSE);
        // 数据库查询默认只读（实施文档 §27），这是安全默认值而非可选项
        features.put("database-readonly", Boolean.TRUE);
        features.put("ai-ops", Boolean.FALSE);
        features.put("ai-sql", Boolean.FALSE);
        return Map.copyOf(features);
    }

    /**
     * 默认配置项定义。
     *
     * @param value 默认值
     * @param type  值类型
     */
    public record SettingDefault(String value, SettingValueType type) {
    }
}
