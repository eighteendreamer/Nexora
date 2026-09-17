package com.nexora.system.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.api.FeatureFlagFacade;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.model.FlagResolution;
import com.nexora.system.domain.service.ConfigResolver;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 功能开关读取门面实现。
 *
 * <p><strong>判定一律走 {@link ConfigResolver}</strong>：本类不自己合并「租户优先」。
 * 平台级关闭是硬关，若调用方（或本类）自行合并，平台就失去了紧急关停能力——
 * 而这个能力只在事故时用得上，平时不会发现它坏了（决策 D12）。
 *
 * <p>开关编码集合复用 {@link FeatureFlagQueryService}：编码枚举规则（平台已定义 ∪
 * 该租户配置过的）只允许有一处实现，否则门面与 HTTP 接口会给出不同的开关集合。
 */
@Service
@Transactional(readOnly = true)
public class FeatureFlagFacadeImpl implements FeatureFlagFacade {

    private final ConfigResolver configResolver;
    private final FeatureFlagQueryService featureFlagQueryService;

    /**
     * 构造门面实现。
     *
     * @param configResolver         两级配置回落解析器
     * @param featureFlagQueryService 功能开关读用例（复用其编码枚举规则）
     */
    public FeatureFlagFacadeImpl(
            ConfigResolver configResolver, FeatureFlagQueryService featureFlagQueryService) {
        this.configResolver = configResolver;
        this.featureFlagQueryService = featureFlagQueryService;
    }

    @Override
    public boolean isEnabled(long tenantId, String code) {
        FlagCode flagCode = parseCode(code);
        return flagCode != null && configResolver.isFlagEnabled(tenantId, flagCode);
    }

    @Override
    public Map<String, Boolean> effectiveFlags(long tenantId) {
        List<FlagResolution> resolutions = featureFlagQueryService.listFlags(tenantId);
        Map<String, Boolean> effective = new LinkedHashMap<>();
        for (FlagResolution resolution : resolutions) {
            effective.put(resolution.code().value(), resolution.effective());
        }
        return effective;
    }

    /**
     * 解析开关编码。
     *
     * <p>格式非法的编码不可能存在于库中，按「平台未定义」处理并返回 {@code false}：
     * 平台没定义就等于平台没开。若在这里抛异常，任何模块拼错一个编码都会让业务请求
     * 变成 500，而正确答案本是「关闭」。
     *
     * @param code 开关编码
     * @return 编码值对象，格式非法或为空时返回 {@code null}
     */
    private static FlagCode parseCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return FlagCode.of(code);
        } catch (NexoraException malformed) {
            return null;
        }
    }
}
