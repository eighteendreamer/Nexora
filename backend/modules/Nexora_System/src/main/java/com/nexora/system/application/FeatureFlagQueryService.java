package com.nexora.system.application;

import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.model.FlagResolution;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import com.nexora.system.domain.service.ConfigResolver;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 功能开关读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §5。
 *
 * <p>每条返回 {@link FlagResolution}（含 {@code effective}），而不是裸的配置值：
 * 平台硬关时租户配置可能是 {@code true} 而 {@code effective} 是 {@code false}，
 * 把两者分开表达，管理界面才能明确告诉管理员「你开了，但平台关了，所以不生效」——
 * 否则他会反复改配置并怀疑系统有 bug（决策 D25）。
 *
 * <p><strong>判定一律走 {@link ConfigResolver#resolveFlag}</strong>：
 * 本类不自己合并「租户优先」，否则平台就会失去紧急关停能力。
 */
@Service
@Transactional(readOnly = true)
public class FeatureFlagQueryService {

    private final FeatureFlagRepository featureFlagRepository;
    private final ConfigResolver configResolver;

    /**
     * 构造服务。
     *
     * @param featureFlagRepository 功能开关仓储（仅用于枚举编码）
     * @param configResolver        两级配置回落解析器
     */
    public FeatureFlagQueryService(
            FeatureFlagRepository featureFlagRepository, ConfigResolver configResolver) {
        this.featureFlagRepository = featureFlagRepository;
        this.configResolver = configResolver;
    }

    /**
     * 查某租户的全部开关判定结果。
     *
     * <p>编码集合是「平台已定义的开关 ∪ 该租户配置过的开关」，逐个交给
     * {@code ConfigResolver} 判定。
     *
     * <p><strong>只有租户级记录、平台从未定义的开关一律不生效</strong>：
     * 平台没有定义就等于平台没开，按平台硬关处理。这是刻意的——
     * 否则任何租户都能通过写一条记录给自己打开一个平台从未批准的功能。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @return 开关判定结果列表
     */
    public List<FlagResolution> listFlags(long tenantId) {
        Set<FlagCode> codes = new LinkedHashSet<>();
        featureFlagRepository
                .findAll(FeatureFlag.PLATFORM_TENANT_ID)
                .forEach(flag -> codes.add(flag.code()));
        if (tenantId != FeatureFlag.PLATFORM_TENANT_ID) {
            featureFlagRepository.findAll(tenantId).forEach(flag -> codes.add(flag.code()));
        }
        return codes.stream().map(code -> configResolver.resolveFlag(tenantId, code)).toList();
    }
}
