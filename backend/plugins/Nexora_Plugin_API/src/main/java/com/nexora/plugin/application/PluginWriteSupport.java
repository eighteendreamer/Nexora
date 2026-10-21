package com.nexora.plugin.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.plugin.domain.PluginErrorCode;
import org.springframework.stereotype.Component;

/**
 * M23 写操作的公共动作载体（照 M14–M22 同款）。
 *
 * <h2>⚠️ 审计动作<b>恰好 5 个</b>（{@code 06} §三）</h2>
 * <p>架构守卫数这里的常量（单一来源，{@code MEMORY.md} 1.6）。
 *
 * <h2>⚠️ {@code validate} 也要审计</h2>
 * <p>它是**唯一**一个「会改变 {@code validatedAt} 从而解锁 enable」的动作。
 * 只审计 enable 而不审计 validate，就答不出「谁在什么时候让它变成可启用的」。
 */
@Component("pluginWriteSupport")
public class PluginWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "plugin";

    /** 登记 / 改登记。 */
    public static final String ACTION_REGISTRATION_SAVE = "plugin.registration.save";

    /** 校验（⚠️ 会解锁 enable）。 */
    public static final String ACTION_REGISTRATION_VALIDATE = "plugin.registration.validate";

    /** 登记为可用。 */
    public static final String ACTION_REGISTRATION_ENABLE = "plugin.registration.enable";

    /** 停用。 */
    public static final String ACTION_REGISTRATION_DISABLE = "plugin.registration.disable";

    /** 删除登记。 */
    public static final String ACTION_REGISTRATION_DELETE = "plugin.registration.delete";

    private final AuditEventPublisher auditPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布器（Core 端口）
     */
    public PluginWriteSupport(AuditEventPublisher auditPublisher) {
        this.auditPublisher = auditPublisher;
    }

    /**
     * 写一条审计。
     *
     * @param resourceId 资源标识
     * @param action     动作名（本类常量）
     * @param highRisk   是否高危（本模块**全部**高危）
     * @param detail     明细
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁冲突（409）。
     *
     * @return 异常
     */
    public static NexoraException concurrent() {
        return new NexoraException(
                PluginErrorCode.PLUGIN_VERSION_CONFLICT, "数据已被他人修改（刷新后重试）");
    }

    /**
     * 校验期望版本与当前版本一致。
     *
     * @param clientVersion  请求里的版本（可空）
     * @param currentVersion 当前版本
     */
    public static void requireVersionMatches(Long clientVersion, long currentVersion) {
        if (clientVersion == null || clientVersion != currentVersion) {
            throw concurrent();
        }
    }
}
