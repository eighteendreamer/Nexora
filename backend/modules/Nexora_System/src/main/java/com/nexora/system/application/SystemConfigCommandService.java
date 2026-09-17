package com.nexora.system.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.config.ConfigOrigin;
import com.nexora.core.config.ResolvedConfig;
import com.nexora.system.application.command.SetSystemConfigCommand;
import com.nexora.system.domain.SystemErrorCode;
import com.nexora.system.domain.event.ConfigChangedEvent;
import com.nexora.system.domain.model.ConfigKey;
import com.nexora.system.domain.model.ConfigValueType;
import com.nexora.system.domain.model.SystemConfig;
import com.nexora.system.domain.repository.SystemConfigRepository;
import com.nexora.system.domain.service.ConfigResolver;
import java.util.Locale;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 系统参数写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §4.3 / §4.4。
 *
 * <p><strong>读取一律走 {@link ConfigResolver}</strong>：本类需要「当前生效的定义」时
 * 也走它，而不是自己写「先查租户再查平台」——回落逻辑只允许有一处实现，
 * 否则迟早出现「有的配置会回落、有的不会」，而这类 bug 只在特定租户下复现。
 *
 * <p>写入不要求二次确认（{@code 04-api-contract.md} §1.2 的高危操作清单里没有它）：
 * 明文密钥在结构上就写不进来——敏感项只接受 {@code vault://} 引用。
 */
@Service
public class SystemConfigCommandService {

    private final SystemConfigRepository systemConfigRepository;
    private final ConfigResolver configResolver;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    /**
     * 构造服务。
     *
     * @param systemConfigRepository 系统参数仓储
     * @param configResolver         两级配置回落解析器
     * @param eventPublisher         领域事件发布器
     * @param auditPublisher         审计发布器
     */
    public SystemConfigCommandService(
            SystemConfigRepository systemConfigRepository,
            ConfigResolver configResolver,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.systemConfigRepository = systemConfigRepository;
        this.configResolver = configResolver;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 设置系统参数（含租户覆盖；{@code tenantId = 0} 表示平台默认）。
     *
     * <p>三重校验，顺序刻意如此：
     * <ol>
     *   <li>不可编辑的配置先拒绝——若先校验值，管理员会收到「值不合法」这种
     *       把他引向错误方向的提示；</li>
     *   <li>敏感项必须是 {@code vault://} 引用——领域构造器也拦，但这里能给出
     *       「哪个配置项、为什么」的可读错误，而不是一条约束违例；</li>
     *   <li>值必须能被声明的类型解析（由领域构造器完成）。</li>
     * </ol>
     *
     * <p>{@code sensitive} 与 {@code editable} 是配置项的<strong>元属性</strong>，
     * 取自当前生效的定义（租户覆盖优先、否则平台默认），界面写入不得改写它们。
     *
     * @param tenantId 租户标识，{@code 0} 表示平台默认
     * @param command  设置命令
     * @return 保存后的配置
     * @throws NexoraException 配置不可编辑、敏感值非引用或值与类型不匹配
     */
    @Transactional
    public SystemConfig setConfig(long tenantId, SetSystemConfigCommand command) {
        ConfigKey key = ConfigKey.of(command.key());
        SystemConfig defined = configResolver
                .resolveConfig(tenantId, key)
                .map(ResolvedConfig::value)
                .orElse(null);
        if (defined != null) {
            defined.assertEditable();
        }
        boolean sensitive = defined != null && defined.sensitive();
        assertSensitiveReference(key, sensitive, command.value());
        ConfigValueType valueType = resolveValueType(key, command.valueType(), defined);
        SystemConfig config = SystemConfig.of(
                tenantId,
                key,
                command.value(),
                valueType,
                normalize(command.description()),
                sensitive,
                defined == null || defined.editable());
        SystemConfig saved = systemConfigRepository.save(config);
        ConfigOrigin origin = originOf(tenantId);
        eventPublisher.publishEvent(ConfigChangedEvent.of(tenantId, key.value(), origin.name()));
        // 审计只记键与来源：配置值可能是第三方 Key，落进审计就等于泄露
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.config.set",
                key.value(),
                false,
                "设置配置 " + key.value() + "（来源 " + origin + "，值类型 " + valueType + "）");
        return saved;
    }

    /**
     * 删除配置 = 恢复平台默认。
     *
     * <p><strong>恢复默认是删除租户级记录，而不是把平台值写回租户级</strong>：
     * 写回会把「继承」变成「覆盖」，之后就再也回不到继承态——平台以后调整默认值时
     * 这个租户不会跟着变，而管理员从界面上看不出任何区别。
     *
     * <p>租户本来就没有覆盖时返回 {@code CONFIG_NOT_FOUND}：静默成功会让键名写错
     * 的人以为「已经恢复了」。
     *
     * <p>注意 {@code tenantId = 0} 时删除的是平台默认<strong>本身</strong>，
     * 所有继承它的租户都会失去兜底值；管理界面的「恢复默认」只传租户标识。
     *
     * @param tenantId 租户标识
     * @param key      配置键
     * @throws NexoraException 该租户未覆盖此配置
     */
    @Transactional
    public void deleteConfig(long tenantId, String key) {
        ConfigKey configKey = ConfigKey.of(key);
        if (!systemConfigRepository.delete(tenantId, configKey)) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_NOT_FOUND,
                    "租户 " + tenantId + " 未覆盖配置 " + configKey.value() + "，无需恢复默认");
        }
        ConfigOrigin origin = originOf(tenantId);
        eventPublisher.publishEvent(
                ConfigChangedEvent.of(tenantId, configKey.value(), origin.name()));
        CommandSupport.audit(
                auditPublisher,
                "system",
                "system.config.delete",
                configKey.value(),
                false,
                "删除配置 " + configKey.value() + "（恢复平台默认，来源 " + origin + "）");
    }

    // ------------------------------------------------------------ 内部

    /**
     * 决定写入使用哪个值类型。
     *
     * <p>已存在的配置键沿用其已声明的类型：改类型会让既有读取方解析失败，
     * 而它散落在别的模块里，本模块无法一次性修正。显式传入不同值时直接拒绝，
     * 而不是静默忽略——静默忽略会让调用方以为改成功了。
     */
    private static ConfigValueType resolveValueType(
            ConfigKey key, String rawType, SystemConfig defined) {
        if (defined != null) {
            if (rawType != null
                    && !rawType.isBlank()
                    && !defined.valueType().name().equalsIgnoreCase(rawType.trim())) {
                throw new NexoraException(
                        SystemErrorCode.CONFIG_VALUE_INVALID,
                        "配置 " + key.value() + " 已声明值类型 " + defined.valueType().name()
                                + "，不接受改为 " + rawType.trim());
            }
            return defined.valueType();
        }
        if (rawType == null || rawType.isBlank()) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID,
                    "新配置 " + key.value() + " 必须声明值类型（STRING / NUMBER / BOOLEAN / JSON）");
        }
        try {
            return ConfigValueType.valueOf(rawType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID, "不支持的值类型：" + rawType);
        }
    }

    /** 敏感项只接受密钥管理引用，给出可读错误（数据库 CHECK 与领域构造器是兜底）。 */
    private static void assertSensitiveReference(ConfigKey key, boolean sensitive, String value) {
        if (!sensitive || value == null || value.isBlank()) {
            return;
        }
        if (!value.startsWith(SystemConfig.VAULT_PREFIX)) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_SENSITIVE_NOT_ALLOWED,
                    "配置 " + key.value() + " 为敏感项，只接受 " + SystemConfig.VAULT_PREFIX
                            + " 引用，不接受明文");
        }
    }

    private static ConfigOrigin originOf(long tenantId) {
        return tenantId == SystemConfig.PLATFORM_TENANT_ID
                ? ConfigOrigin.PLATFORM_DEFAULT
                : ConfigOrigin.TENANT;
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
