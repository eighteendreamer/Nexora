package com.nexora.system.application;

import com.nexora.core.audit.AuditEvent;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import java.util.Objects;

/**
 * 写用例共享支撑（M04 版本）。
 *
 * <p>只承载两类<strong>横切</strong>动作：高危操作的二次确认校验与审计写入。
 * 两者都与具体业务无关，且在 6 个命令服务中一字不差地重复出现。
 *
 * <p>刻意<strong>不</strong>接收任何业务参数（没有仓储、没有聚合、没有命令对象），
 * 因此不会演变成业务垃圾桶。
 *
 * <p><strong>与 M03 的 {@code com.nexora.iam.application.CommandSupport} 重复，待上提到 Core 统一</strong>：
 * 那份是 package-private，跨模块无法复用，只能照抄一份。两份实现除审计资源类型
 * （{@code iam} / {@code system}）外完全一致——重复的代价不只是行数，而是
 * 「二次确认」这类<strong>安全语义</strong>会随抄写次数逐渐走样（比如某一份被改成
 * 默认放行）。建议下一步把确认校验与审计发布上提到 {@code com.nexora.core}，
 * 各模块只传自己的资源类型。
 */
final class SystemCommandSupport {

    /** 审计资源类型，与 M05 的检索维度对齐。 */
    private static final String RESOURCE_TYPE = "system";

    private SystemCommandSupport() {
    }

    /**
     * 校验高危操作的二次确认。
     *
     * <p>复用平台通用错误码 {@code CONFIRMATION_REQUIRED}，与 M01/M02/M03 保持同一语义：
     * 客户端必须显式声明「我知道自己在做什么」，而不是靠一个默认勾选蒙混过去。
     *
     * @param confirmed 客户端显式声明的确认位
     * @param action    动作描述，用于拼出可读的拒绝信息
     * @throws NexoraException 未确认
     */
    static void requireConfirmed(boolean confirmed, String action) {
        if (!confirmed) {
            throw new NexoraException(
                    ErrorCode.CONFIRMATION_REQUIRED, action + "属高危操作，需二次确认");
        }
    }

    /**
     * 写入审计。
     *
     * <p>调用点必须位于持久化<strong>之后</strong>，否则会出现「审计说改了、实际没改」。
     *
     * @param publisher 审计发布器
     * @param action    动作，形如 {@code system.config.set}
     * @param targetId  资源标识（配置键 / 菜单 id / 字段 id 等）
     * @param highRisk  是否高危
     * @param detail    明细，<strong>禁止写入系统参数的值、密钥与密码</strong>
     */
    static void audit(
            AuditEventPublisher publisher,
            String action,
            String targetId,
            boolean highRisk,
            String detail) {
        publisher.publish(new AuditEvent(
                action,
                RESOURCE_TYPE,
                targetId,
                TenantContext.get(),
                null,
                true,
                highRisk,
                Objects.requireNonNullElse(detail, ""),
                Instant.now()));
    }
}
