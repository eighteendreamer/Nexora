package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.application.command.UpdateThemeCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.event.ThemeChangedEvent;
import com.nexora.system.domain.model.Theme;
import com.nexora.system.domain.model.ThemeCode;
import com.nexora.system.domain.model.ThemeVariables;
import com.nexora.system.domain.repository.ThemeRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 主题写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §9。
 *
 * <p><strong>白名单校验不在这里</strong>：它由 {@link ThemeVariables} 的构造器强制，
 * 因此「某个写入路径忘了校验」在结构上不可能发生。本类只负责取当前生效的主题、
 * 落库、发事件与写审计。
 *
 * <p><strong>只支持覆盖已有主题</strong>：契约 §9 只有 {@code PUT}，没有新建主题的接口。
 * 对未知编码返回 {@code SYS_THEME_NOT_FOUND}，而不是顺手创建一套——那会让任意租户
 * 用任意编码造出主题，主题就不再是「平台定义的展示契约」了。
 *
 * <p>写入不需要二次确认：主题变量被白名单限制在颜色与圆角，
 * 既不能注入 CSS 也不能影响权限（契约 §1.2 的高危操作清单里没有它）。
 */
@Service
public class ThemeCommandService {

    private final ThemeRepository themeRepository;
    private final ThemeQueryService themeQueryService;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param themeRepository   主题仓储
     * @param themeQueryService 主题读用例（判断编码是否已有生效主题）
     * @param eventPublisher    领域事件发布器
     * @param auditPublisher    审计发布器
     */
    public ThemeCommandService(
            ThemeRepository themeRepository,
            ThemeQueryService themeQueryService,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.themeRepository = themeRepository;
        this.themeQueryService = themeQueryService;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 更新主题（含租户覆盖；{@code tenantId = 0} 表示改平台默认主题）。
     *
     * <p>返回落库后的完整主题而不是写入值：前端保存后要立刻用最新变量重绘预览，
     * 回显请求体就绕开了「空值被丢弃、键被规范化」这两步，
     * 界面会显示成与库里不一致的样子。
     *
     * @param tenantId  租户标识，{@code 0} 表示平台默认
     * @param themeCode 主题编码
     * @param command   更新命令
     * @return 更新后的主题
     * @throws NexoraException 主题不存在或变量越界
     */
    @Transactional
    public Theme updateTheme(long tenantId, String themeCode, UpdateThemeCommand command) {
        ThemeCode code = ThemeCode.of(themeCode);
        Theme defined = themeQueryService
                .findTheme(tenantId, code)
                .orElseThrow(() -> new NexoraException(
                        SystemErrorCode.THEME_NOT_FOUND, "主题不存在：" + code.value()));
        // 白名单校验发生在这一行：越界键在这里抛 THEME_VARIABLE_NOT_ALLOWED
        ThemeVariables variables = ThemeVariables.of(command.variables());
        // 以「当前生效的主题」为基底：名称缺省时沿用、isDefault 一并继承，
        // 再换到调用方租户上——租户改平台默认主题时，落库的是租户级覆盖行
        Theme saved = themeRepository.save(
                defined.withTenant(tenantId).update(command.name(), variables));
        eventPublisher.publishEvent(ThemeChangedEvent.of(tenantId, code.value()));
        // 审计只记变量键：取值是颜色，本身不敏感，但没必要把整份变量抄进审计
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.theme.update",
                code.value(),
                false,
                "更新主题 " + code.value() + "（变量键：" + variables.values().keySet() + "）");
        return saved;
    }
}
