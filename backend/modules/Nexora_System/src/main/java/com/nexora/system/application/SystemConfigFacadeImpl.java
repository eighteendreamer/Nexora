package com.nexora.system.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.api.SystemConfigFacade;
import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.service.ConfigResolver;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统参数读取门面实现。
 *
 * <p><strong>只做类型转换与默认值兜底，回落一律交给 {@link ConfigResolver}</strong>：
 * 本类不写「先查租户再查平台」。一旦这里也写一份，回落就有了第二处实现，
 * 迟早出现「有的调用方会回落、有的不会」——而这类 bug 只在特定租户下复现，极难排查。
 *
 * <p>实现放在 {@code application} 而非 {@code api}：api 包是对外契约，只承载接口与
 * 契约类型，转换与兜底逻辑必须在包外（与 M03 的 {@code IamQueryFacadeImpl} 同一取舍）。
 *
 * <p>{@link ResolvedConfig} 已上提到 {@code com.nexora.core.config}，api 与 domain
 * 引用的是同一个类型，因此本类不再需要按全限定名区分两份同名类型。
 */
@Service
@Transactional(readOnly = true)
public class SystemConfigFacadeImpl implements SystemConfigFacade {

    private final ConfigResolver configResolver;

    /**
     * 构造门面实现。
     *
     * @param configResolver 两级配置回落解析器
     */
    public SystemConfigFacadeImpl(ConfigResolver configResolver) {
        this.configResolver = configResolver;
    }

    @Override
    public Optional<ResolvedConfig<String>> findString(long tenantId, String key) {
        return resolve(tenantId, key).map(resolved -> toApi(resolved, resolved.value().value()));
    }

    @Override
    public Optional<ResolvedConfig<Integer>> findInt(long tenantId, String key) {
        return resolve(tenantId, key).flatMap(resolved -> parseInt(resolved.value().value())
                .map(parsed -> toApi(resolved, parsed)));
    }

    @Override
    public Optional<ResolvedConfig<Boolean>> findBoolean(long tenantId, String key) {
        return resolve(tenantId, key).map(
                resolved -> toApi(resolved, parseBoolean(resolved.value().value())));
    }

    @Override
    public int getIntOrDefault(long tenantId, String key, int defaultValue) {
        ConfigKey configKey = parseKey(key);
        if (configKey == null) {
            return defaultValue;
        }
        return configResolver.resolveInt(tenantId, configKey, defaultValue);
    }

    // ------------------------------------------------------------ 内部

    /**
     * 按「租户覆盖优先、否则平台默认」解析配置。
     *
     * <p>返回的 {@link ResolvedConfig} 来自 {@code com.nexora.core.config}，
     * 与门面对外暴露的是同一个类型——领域解析结果与对外契约不再需要两套同名类型。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @return 解析结果，键格式非法或两处都未配置时为空
     */
    private Optional<ResolvedConfig<SystemConfig>> resolve(long tenantId, String key) {
        ConfigKey configKey = parseKey(key);
        if (configKey == null) {
            return Optional.empty();
        }
        return configResolver.resolveConfig(tenantId, configKey);
    }

    /**
     * 解析配置键。
     *
     * <p>格式非法的键不可能存在于库中，按「未配置」返回空而不是抛异常：
     * 门面的语义是「查不到就返回空」，让调用方为拼错一个键去写 try/catch
     * 只会促使它们干脆不查。
     *
     * @param key 配置键
     * @return 配置键值对象，格式非法或为空时返回 {@code null}
     */
    private static ConfigKey parseKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        try {
            return ConfigKey.of(key);
        } catch (NexoraException malformed) {
            return null;
        }
    }

    /**
     * 按整数解析取值。
     *
     * <p>无法解析时返回空，与 {@code ConfigResolver#resolveInt} 回落默认值同一语义：
     * 调用方改用 {@code getIntOrDefault} 即可拿到默认值。
     *
     * @param raw 原始值
     * @return 整数值，为空或无法解析时为空
     */
    private static Optional<Integer> parseInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new BigDecimal(raw.trim()).intValue());
        } catch (NumberFormatException malformed) {
            return Optional.empty();
        }
    }

    /** 按布尔解析取值：与 {@code ConfigResolver#resolveBoolean} 一致，非 true 即 false。 */
    private static boolean parseBoolean(String raw) {
        return raw != null && Boolean.parseBoolean(raw.trim());
    }

    /**
     * 把领域解析结果转成对外取值。
     *
     * <p>来源直接取 {@code resolved.origin()}：两侧共用 Core 的 {@code ConfigOrigin}，
     * 不必再靠 {@code isTenantOverride()} 反推（那是两份同名枚举时代的规避写法）。
     *
     * @param resolved 解析结果
     * @param value    已按目标类型转换的取值
     * @param <T>      值类型
     * @return 带来源的取值
     */
    private static <T> ResolvedConfig<T> toApi(ResolvedConfig<SystemConfig> resolved, T value) {
        return new ResolvedConfig<>(value, resolved.origin(), resolved.sourceTenantId());
    }
}
