package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.config.ConfigOrigin;
import com.nexora.system.application.command.SetFeatureFlagCommand;
import com.nexora.system.domain.event.FeatureFlagChangedEvent;
import com.nexora.system.domain.model.FeatureFlag;
import com.nexora.system.domain.model.FlagCode;
import com.nexora.system.domain.repository.FeatureFlagRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 功能开关写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §5。
 *
 * <p><strong>平台硬关不在这里实现</strong>：本类只负责按 {@code (tenantId, code)} 落库。
 * 「平台级关闭时租户配置无效」由 {@link com.nexora.system.domain.service.ConfigResolver}
 * 统一判定——若这里再写一套判断，就会出现两处「平台硬关」，
 * 而它们迟早会不一致（决策 D12）。
 *
 * <p>因此平台关闭时<strong>允许</strong>租户写入 {@code enabled = true}：
 * 意图需要被记录，管理界面才能明确告诉管理员「你开了，但平台关了，所以不生效」，
 * 而不是让他反复改配置并怀疑系统有 bug。
 */
@Service
public class FeatureFlagCommandService {

    private final FeatureFlagRepository featureFlagRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param featureFlagRepository 功能开关仓储
     * @param eventPublisher        领域事件发布器
     * @param auditPublisher        审计发布器
     */
    public FeatureFlagCommandService(
            FeatureFlagRepository featureFlagRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.featureFlagRepository = featureFlagRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 设置功能开关（按租户 + 编码）。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param command  设置命令
     * @return 保存后的开关
     */
    @Transactional
    public FeatureFlag setFlag(long tenantId, SetFeatureFlagCommand command) {
        FlagCode code = FlagCode.of(command.code());
        FeatureFlag flag = FeatureFlag.of(
                tenantId, code, command.enabled(), normalize(command.description()));
        FeatureFlag saved = featureFlagRepository.save(flag);
        ConfigOrigin origin = tenantId == FeatureFlag.PLATFORM_TENANT_ID
                ? ConfigOrigin.PLATFORM_DEFAULT
                : ConfigOrigin.TENANT;
        eventPublisher.publishEvent(
                FeatureFlagChangedEvent.of(tenantId, code.value(), command.enabled()));
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.feature-flag.set",
                code.value(),
                false,
                "设置开关 " + code.value() + " = " + command.enabled() + "（来源 " + origin + "）");
        return saved;
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
