package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.application.command.DisableModuleCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.event.ModuleToggledEvent;
import com.nexora.system.domain.model.ModuleRegistration;
import com.nexora.system.domain.repository.ModuleRegistrationRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 模块启停写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §3。模块是平台级运维数据，方法不带 {@code tenantId}。
 *
 * <p><strong>本服务只写库与发事件</strong>：真正让「模块被禁用」生效的是 M00 刷新
 * {@code ModuleRegistry}，各模块自己的写守卫也仍归各模块——谁被关掉谁负责拒绝
 * （{@code 01-module-design.md} §2.2）。本服务不替别人拦请求。
 */
@Service
public class ModuleCommandService {

    private final ModuleRegistrationRepository moduleRegistrationRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param moduleRegistrationRepository 模块注册仓储
     * @param eventPublisher               领域事件发布器
     * @param auditPublisher               审计发布器
     */
    public ModuleCommandService(
            ModuleRegistrationRepository moduleRegistrationRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.moduleRegistrationRepository = moduleRegistrationRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 启用模块。
     *
     * <p>启用不需要二次确认：它是恢复性操作，最坏结果是某个模块又可以被访问——
     * 而停用才是「让别人的功能突然不可用」的那一侧。
     *
     * @param moduleName 模块短名
     * @return 启用后的注册信息
     * @throws NexoraException 模块未注册
     */
    @Transactional
    public ModuleRegistration enableModule(String moduleName) {
        ModuleRegistration registration = requireModule(moduleName);
        ModuleRegistration saved = moduleRegistrationRepository.save(registration.toggle(true));
        eventPublisher.publishEvent(ModuleToggledEvent.of(moduleName, true));
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.module.enable",
                moduleName,
                false,
                "启用模块 " + moduleName);
        return saved;
    }

    /**
     * 停用模块（高危，需二次确认）。
     *
     * <p>停用会让该模块的写操作全部返回 {@code MODULE_DISABLED}，影响所有租户，
     * 因此必须显式确认。核心模块（{@code core}）直接拒绝：它是所有模块的基础，
     * 停掉它等于整个系统不可用（{@code 02-domain-model.md} §3）。
     *
     * @param moduleName 模块短名
     * @param command    停用命令
     * @return 停用后的注册信息
     * @throws NexoraException 模块未注册、核心模块或未二次确认
     */
    @Transactional
    public ModuleRegistration disableModule(String moduleName, DisableModuleCommand command) {
        CommandSupport.requireConfirmed(command.confirmed(), "停用模块");
        ModuleRegistration registration = requireModule(moduleName);
        // 显式先断言一次：核心模块在写入前就失败，错误信息也更明确
        registration.assertCanDisable();
        ModuleRegistration saved = moduleRegistrationRepository.save(registration.toggle(false));
        eventPublisher.publishEvent(ModuleToggledEvent.of(moduleName, false));
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.module.disable",
                moduleName,
                true,
                "停用模块 " + moduleName + "，原因：" + normalizeReason(command.reason()));
        return saved;
    }

    private ModuleRegistration requireModule(String moduleName) {
        if (moduleName == null || moduleName.isBlank()) {
            throw new NexoraException(SystemErrorCode.MODULE_NOT_FOUND, "模块短名不能为空");
        }
        return moduleRegistrationRepository
                .find(moduleName.trim())
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.MODULE_NOT_FOUND, "模块未注册：" + moduleName));
    }

    private static String normalizeReason(String reason) {
        return reason == null || reason.isBlank() ? "未填写" : reason.trim();
    }
}
