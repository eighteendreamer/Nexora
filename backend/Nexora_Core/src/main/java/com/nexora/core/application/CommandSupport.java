package com.nexora.core.application;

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
 * 写用例共享支撑（平台统一实现）。
 *
 * <p>只承载三类<strong>横切</strong>动作：高危操作的二次确认校验、领域事件发布、审计写入。
 * 三者都与具体业务无关，且在多个模块的命令服务中一字不差地重复出现。
 *
 * <p><strong>为什么放在 Core</strong>：这三件事是<strong>跨模块共享的平台契约</strong>，
 * 而不是某个模块的业务规则——
 * <ul>
 *   <li>二次确认的拒绝语义（错误码 {@code CONFIRMATION_REQUIRED}）必须全平台一致。
 *       它是一道安全闸门，各模块各写一份，闸门就会随抄写次数逐渐走样
 *       （例如某一份被改成默认放行），而这类缺陷不会在任何单模块测试里暴露。</li>
 *   <li>审计事件的字段填充规则（租户上下文、成功位、时间戳）必须全平台一致，
 *       否则同一个审计表里会出现两种口径，检索与合规核对都会失真。</li>
 *   <li>领域事件的发布时机约定（持久化之后、订阅方 AFTER_COMMIT）必须全平台一致。</li>
 * </ul>
 * 放在 Core 后，各模块只传自己的资源类型与动作名，语义只有一处实现。
 *
 * <p>本类曾以 package-private 副本的形式存在于 Nexora_Organization（M02）、Nexora_IAM（M03）
 * 与 Nexora_System（M04），三份实现除审计资源类型外完全相同；因 package-private
 * 无法跨模块复用，只能照抄。上提后副本已删除，调用方一律引用本类。
 *
 * <p><strong>为什么不做成基类</strong>：命令服务之间没有「is-a」关系，
 * 用继承复用横切逻辑会让子类被迫继承一个它并不需要的父类型。
 * <strong>为什么不是 Utility 大杂烩</strong>：本类刻意<strong>不</strong>接收任何业务参数
 * （没有仓储、没有聚合、没有命令对象），因此不会演变成业务垃圾桶。
 *
 * <p>本类无状态且不可实例化，只提供静态方法。
 */
public final class CommandSupport {

    private CommandSupport() {
    }

    /**
     * 校验高危操作的二次确认。
     *
     * <p>客户端必须显式声明「我知道自己在做什么」，而不是靠一个默认勾选蒙混过去。
     *
     * <p><strong>为什么参数是包装类型 {@link Boolean} 而不是原始 {@code boolean}</strong>：
     * 请求体里的 {@code confirmed} 字段缺失时，JSON 反序列化得到的是 {@code null}，
     * 而契约把「没传确认」与「确认了」定义为两种不同的结果
     * （{@code 04-api-contract.md} §1.8：{@code confirmed} 不为 {@code true} → 428）。
     * 若这里收原始类型，调用方传入的 {@code null} 会在<strong>方法入口处自动拆箱</strong>
     * 抛 {@code NullPointerException}，被全局异常处理器兜成 500「服务器内部错误」——
     * 调用方看到 500 会去查服务端故障，而真正的原因只是请求少传了一个字段。
     * 收包装类型后，{@code null} 走「未确认」分支，稳定返回 428。
     *
     * <p><strong>这是全平台二次确认语义的唯一实现</strong>（AGENTS.md：同一规则只能有
     * 一个可信实现）：调用方<strong>不得</strong>在传参前用
     * {@code Boolean.TRUE.equals(...)} 之类的写法自行归一，否则「null 视为未确认」
     * 这条规则就出现了第二套链路，闸门会随抄写次数逐渐走样。
     *
     * @param confirmed 客户端显式声明的确认位；{@code null} 表示未声明，等价于未确认
     * @param action    动作描述，用于拼出可读的拒绝信息
     * @throws NexoraException 未确认（含未声明）
     */
    public static void requireConfirmed(Boolean confirmed, String action) {
        if (!Boolean.TRUE.equals(confirmed)) {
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
    public static void publish(ApplicationEventPublisher publisher, List<Object> events) {
        events.forEach(publisher::publishEvent);
    }

    /**
     * 写入审计。
     *
     * <p>调用点必须位于持久化<strong>之后</strong>，否则会出现「审计说改了、实际没改」。
     *
     * <p><strong>资源类型由调用方传入</strong>：各模块的副本原本把资源类型写死在自己那份里
     * （{@code iam} / {@code system}），上提到 Core 后不能再假定某一个值。
     * 之所以不做「从 {@code action} 前缀推导」这种隐式处理：资源类型是审计检索与合规核对的
     * 主维度，一旦某个动作名不符合 {@code 模块.实体.动作} 约定，推导就会静默写错类别，
     * 而这种错误在测试里几乎不可见。显式传参让每个调用点的类别一眼可查。
     *
     * @param publisher    审计发布器
     * @param resourceType 审计资源类型，如 {@code iam} / {@code system} / {@code organization}
     * @param action       动作，形如 {@code iam.user.disable}
     * @param resourceId   资源标识
     * @param highRisk     是否高危
     * @param detail       明细，<strong>禁止写入密码、散列、密钥或配置值</strong>
     */
    public static void audit(
            AuditEventPublisher publisher,
            String resourceType,
            String action,
            String resourceId,
            boolean highRisk,
            String detail) {
        publisher.publish(new AuditEvent(
                action,
                resourceType,
                resourceId,
                TenantContext.get(),
                null,
                true,
                highRisk,
                Objects.requireNonNullElse(detail, ""),
                Instant.now()));
    }
}
