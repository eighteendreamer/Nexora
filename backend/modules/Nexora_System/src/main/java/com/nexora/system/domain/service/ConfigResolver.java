package com.nexora.system.domain.service;

import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.ConfigOrigin;
import com.nexora.system.domain.model.ConfigValueType;
import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.model.FlagResolution;
import com.nexora.system.domain.model.ResolvedConfig;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import com.nexora.system.domain.repository.SystemConfigRepository;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/**
 * 两级配置的回落解析。
 *
 * <p><strong>本模块最核心的抽象，全模块唯一的回落实现。</strong>
 *
 * <p>所有两级配置（系统参数 / 功能开关 / 主题 / 文件配置 / 国际化 / 字典）
 * 都遵循「平台默认 + 租户覆盖」语义。若让每个配置项自己写回落，
 * 迟早出现「有的配置会回落、有的不会」——而这类 bug 只在特定租户下复现，
 * 极难排查。因此回落逻辑只允许存在于这里，其它地方一律通过本类读取。
 *
 * <p>平台保留租户标识为 {@code 0}，与 M03 的内置角色模板同一约定。
 */
public class ConfigResolver {

    /** 平台保留租户标识，承载平台默认值。 */
    public static final long PLATFORM_TENANT_ID = 0L;

    private final SystemConfigRepository configRepository;
    private final FeatureFlagRepository flagRepository;

    public ConfigResolver(
            SystemConfigRepository configRepository, FeatureFlagRepository flagRepository) {
        this.configRepository = Objects.requireNonNull(configRepository, "配置仓储不能为空");
        this.flagRepository = Objects.requireNonNull(flagRepository, "开关仓储不能为空");
    }

    /**
     * 解析配置取值：先查租户级，未命中回落平台默认。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 带来源的取值；两处都不存在时为空（由调用方决定默认值或报错）
     */
    public Optional<ResolvedConfig<SystemConfig>> resolveConfig(long tenantId, ConfigKey key) {
        // 平台自身读取不递归回落：tenantId = 0 就是平台默认本身
        if (tenantId != PLATFORM_TENANT_ID) {
            Optional<SystemConfig> tenantLevel = configRepository.find(tenantId, key);
            if (tenantLevel.isPresent()) {
                return tenantLevel.map(config -> ResolvedConfig.ofTenant(config, tenantId));
            }
        }
        return configRepository
                .find(PLATFORM_TENANT_ID, key)
                .map(ResolvedConfig::ofPlatformDefault);
    }

    /**
     * 解析字符串配置。
     *
     * @param tenantId     租户标识
     * @param key          配置键
     * @param defaultValue 两处都不存在时的默认值
     * @return 取值
     */
    public String resolveString(long tenantId, ConfigKey key, String defaultValue) {
        return resolveConfig(tenantId, key).map(resolved -> resolved.value().value()).orElse(defaultValue);
    }

    /**
     * 解析整数配置。
     *
     * @param tenantId     租户标识
     * @param key          配置键
     * @param defaultValue 两处都不存在或无法解析时的默认值
     * @return 取值
     */
    public int resolveInt(long tenantId, ConfigKey key, int defaultValue) {
        return resolveConfig(tenantId, key)
                .map(ResolvedConfig::value)
                .map(SystemConfig::value)
                .filter(value -> value != null && !value.isBlank())
                .map(
                        value -> {
                            try {
                                return new BigDecimal(value.trim()).intValue();
                            } catch (NumberFormatException expected) {
                                return defaultValue;
                            }
                        })
                .orElse(defaultValue);
    }

    /**
     * 解析布尔配置。
     *
     * @param tenantId     租户标识
     * @param key          配置键
     * @param defaultValue 两处都不存在时的默认值
     * @return 取值
     */
    public boolean resolveBoolean(long tenantId, ConfigKey key, boolean defaultValue) {
        return resolveConfig(tenantId, key)
                .map(ResolvedConfig::value)
                .map(SystemConfig::value)
                .filter(value -> value != null && !value.isBlank())
                .map(value -> Boolean.parseBoolean(value.trim()))
                .orElse(defaultValue);
    }

    /**
     * 解析配置的声明值类型（用于界面决定输入控件）。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 值类型；两处都不存在时为空
     */
    public Optional<ConfigValueType> resolveValueType(long tenantId, ConfigKey key) {
        return resolveConfig(tenantId, key).map(resolved -> resolved.value().valueType());
    }

    /**
     * 判定功能开关是否生效。
     *
     * <p><strong>平台硬关</strong>：平台级为 {@code false} 时直接返回 {@code false}，
     * 不再看租户配置。否则平台就失去了紧急关停能力——线上出事故时想关一个功能
     * 却发现租户把它打开了，这是最糟的情况。
     *
     * @param tenantId 租户标识
     * @param code     开关编码
     * @return 是否生效
     */
    public boolean isFlagEnabled(long tenantId, FlagCode code) {
        return resolveFlag(tenantId, code).effective();
    }

    /**
     * 解析功能开关的完整判定结果（含「配置值」与「最终是否生效」）。
     *
     * @param tenantId 租户标识
     * @param code     开关编码
     * @return 判定结果
     */
    public FlagResolution resolveFlag(long tenantId, FlagCode code) {
        boolean platformEnabled =
                flagRepository.find(PLATFORM_TENANT_ID, code).map(FeatureFlag::enabled).orElse(false);

        // 平台硬关：租户配置无法覆盖
        if (!platformEnabled) {
            Boolean tenantEnabled =
                    tenantId == PLATFORM_TENANT_ID
                            ? null
                            : flagRepository.find(tenantId, code).map(FeatureFlag::enabled).orElse(null);
            return new FlagResolution(
                    code, tenantEnabled, false, false, ConfigOrigin.PLATFORM_DEFAULT);
        }

        if (tenantId == PLATFORM_TENANT_ID) {
            return new FlagResolution(code, null, true, true, ConfigOrigin.PLATFORM_DEFAULT);
        }

        Optional<FeatureFlag> tenantLevel = flagRepository.find(tenantId, code);
        if (tenantLevel.isEmpty()) {
            // 租户未配置 → 回落平台默认（平台已开，故生效）
            return new FlagResolution(code, null, true, true, ConfigOrigin.PLATFORM_DEFAULT);
        }
        return new FlagResolution(
                code, tenantLevel.get().enabled(), true, tenantLevel.get().enabled(), ConfigOrigin.TENANT);
    }
}
