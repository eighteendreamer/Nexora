package com.nexora.organization.application;

import com.nexora.core.audit.AuditEvent;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 写用例共享支撑。
 *
 * <p>只承载三类<strong>横切</strong>动作：二次确认校验、领域事件发布、审计写入。
 * 三者都与具体业务无关，且在多个命令服务中一字不差地重复出现。
 *
 * <p>为什么不是把这些方法塞进某个基类：命令服务之间没有「is-a」关系，
 * 用继承复用横切逻辑会让子类被迫继承一个它并不需要的父类型。
 * 为什么不是 Utility 大杂烩：本类刻意<strong>不</strong>接收任何业务参数
 * （没有仓储、没有聚合），因此不会演变成业务垃圾桶（AGENTS.md）。
 */
final class CommandSupport {

    private CommandSupport() {
    }

    /**
     * 校验高危操作的二次确认。
     *
     * <p>复用平台通用错误码 {@code CONFIRMATION_REQUIRED}，与 M01 保持同一语义。
     *
     * @param confirmed 客户端显式声明的确认位
     * @param action    动作描述
     * @throws NexoraException 未确认
     */
    static void requireConfirmed(boolean confirmed, String action) {
        if (!confirmed) {
            throw new NexoraException(
                    ErrorCode.CONFIRMATION_REQUIRED, action + "属高危操作，需二次确认");
        }
    }

    /**
     * 发布领域事件。
     *
     * <p>调用点必须位于持久化<strong>之后</strong>；订阅方默认 AFTER_COMMIT，
     * 因此事件到达时数据已落库。
     *
     * @param publisher 事件发布器
     * @param events    待发布事件
     */
    static void publish(ApplicationEventPublisher publisher, List<Object> events) {
        events.forEach(publisher::publishEvent);
    }

    /**
     * 写入审计。
     *
     * @param publisher  审计发布器
     * @param action     动作，形如 {@code organization.department.disable}
     * @param resourceId 资源标识
     * @param highRisk   是否高危
     * @param detail     明细
     */
    static void audit(
            AuditEventPublisher publisher,
            String action,
            String resourceId,
            boolean highRisk,
            String detail) {
        publisher.publish(new AuditEvent(
                action,
                "organization",
                resourceId,
                TenantContext.get(),
                null,
                true,
                highRisk,
                Objects.requireNonNullElse(detail, ""),
                Instant.now()));
    }
}
