package com.nexora.system.application;

import com.nexora.system.application.query.SystemConfigView;
import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.ResolvedConfig;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.SystemConfigRepository;
import com.nexora.system.domain.service.ConfigResolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统参数读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。
 *
 * <p><strong>每条结果都带 {@code origin} 与 {@code platformValue}</strong>：
 * 管理界面必须能区分「租户已覆盖」与「继承平台默认」两种状态，
 * 否则管理员改完配置无法判断哪些是覆盖、哪些是继承，也就<strong>无法安全地
 * 「恢复默认」</strong>——他只能删掉再猜原来的值是什么（决策 D24）。
 *
 * <p>仓储只用来<strong>枚举键</strong>，取值一律交给 {@link ConfigResolver} 回落解析：
 * 本类不写「先查租户再查平台」，否则回落就有了第二份实现。
 */
@Service
@Transactional(readOnly = true)
public class SystemConfigQueryService {

    private final SystemConfigRepository systemConfigRepository;
    private final ConfigResolver configResolver;

    /**
     * 构造服务。
     *
     * @param systemConfigRepository 系统参数仓储（仅用于枚举键）
     * @param configResolver         两级配置回落解析器
     */
    public SystemConfigQueryService(
            SystemConfigRepository systemConfigRepository, ConfigResolver configResolver) {
        this.systemConfigRepository = systemConfigRepository;
        this.configResolver = configResolver;
    }

    /**
     * 查某租户的配置列表（含继承而来的平台默认项）。
     *
     * <p>键的集合是「平台默认键 ∪ 租户覆盖键」：只看租户级会漏掉全部继承项，
     * 管理员就看不到自己还能覆盖哪些配置；只看平台级则会漏掉租户自建的配置键。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param prefix   键前缀过滤（如 {@code storage.}），{@code null} 或空表示不过滤
     * @return 配置读模型列表
     */
    public List<SystemConfigView> listConfigs(long tenantId, String prefix) {
        Map<String, SystemConfig> platformByKey = new LinkedHashMap<>();
        for (SystemConfig config
                : systemConfigRepository.findAll(SystemConfig.PLATFORM_TENANT_ID)) {
            platformByKey.put(config.key().value(), config);
        }
        Map<String, SystemConfig> tenantByKey = new LinkedHashMap<>();
        if (tenantId != SystemConfig.PLATFORM_TENANT_ID) {
            for (SystemConfig config : systemConfigRepository.findAll(tenantId)) {
                tenantByKey.put(config.key().value(), config);
            }
        }
        Set<String> keys = new LinkedHashSet<>(platformByKey.keySet());
        keys.addAll(tenantByKey.keySet());

        String normalizedPrefix = prefix == null ? "" : prefix.trim();
        List<SystemConfigView> views = new ArrayList<>();
        for (String keyValue : keys) {
            if (!normalizedPrefix.isEmpty() && !keyValue.startsWith(normalizedPrefix)) {
                continue;
            }
            ResolvedConfig<SystemConfig> resolved = configResolver
                    .resolveConfig(tenantId, ConfigKey.of(keyValue))
                    .orElse(null);
            if (resolved == null) {
                // 两处都不存在：属于「完全未配置」，不进结果（04-api-contract.md §4.2）
                continue;
            }
            views.add(SystemConfigView.of(resolved, platformByKey.get(keyValue)));
        }
        return views;
    }
}
