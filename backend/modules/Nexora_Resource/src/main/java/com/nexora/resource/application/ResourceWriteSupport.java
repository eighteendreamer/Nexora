package com.nexora.resource.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.resource.domain.ResourceErrorCode;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 资源模块的写支持（{@code 01-module-design} §1）。
 *
 * <h2>⚠️ 与 M10 的 {@code ServerWriteSupport} 同源的三件事</h2>
 * <ol>
 *   <li><strong>事件在持久化之后发布</strong>（订阅方默认 {@code AFTER_COMMIT}）；</li>
 *   <li><strong>审计走 Core 的端口</strong>（不依赖 M05 模块）；</li>
 *   <li><strong>乐观锁的「冲突异常」只有一处构造</strong> ——
 *       散在各处会让「冲突响应的形状」分叉。</li>
 * </ol>
 *
 * <h2>⚠️ 审计动作名是常量（不是散落的字面量）</h2>
 * <p>字符串散落会让「同一个动作出现两种拼写」，而审计查询是按动作名筛的。
 */
@Component
public class ResourceWriteSupport {

    /** 审计的资源类型。 */
    public static final String RESOURCE_TYPE = "resource";

    /** 审计动作：触发发现。 */
    public static final String ACTION_DISCOVER = "resource.discover";

    /** 审计动作：确认 / 取消关联。 */
    public static final String ACTION_LINK = "resource.application.link";

    /** 审计动作：容器操作。 */
    public static final String ACTION_CONTAINER = "resource.container";

    /** 审计动作：清理。 */
    public static final String ACTION_CLEAN = "resource.clean";

    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布端口（Core）
     * @param eventPublisher Spring 事件发布器
     */
    public ResourceWriteSupport(
            AuditEventPublisher auditPublisher, ApplicationEventPublisher eventPublisher) {
        this.auditPublisher = auditPublisher;
        this.eventPublisher = eventPublisher;
    }

    /**
     * 发布领域事件。
     *
     * <p>⚠️ <strong>调用点必须在持久化之后</strong> ——
     * 订阅方默认 {@code AFTER_COMMIT}，因此事件到达时数据已落库。
     *
     * @param events 事件（**空列表合法** —— 表示「这次操作不发事件」）
     */
    public void publish(List<Object> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        events.forEach(eventPublisher::publishEvent);
    }

    /**
     * 写审计。
     *
     * @param resourceId 资源标识（**服务器 id 或应用 id**）
     * @param action     动作名（**用本类的常量**）
     * @param highRisk   是否高危
     * @param detail     详情（**已脱敏**，不含命令全文与凭据）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        // ⚠️ 走 Core 的 `CommandSupport.audit` —— 它负责构造 `AuditEvent`
        //    （自动带上租户上下文、操作人、时间戳）。
        //    `AuditEventPublisher.publish(AuditEvent)` 只接一个参数，
        //    初稿直接按 5 个参数调用 —— **编译期就被拦下了**。
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁版本校验（**冲突异常的唯一定义处**）。
     *
     * <h2>⚠️⚠️ 它曾经是<u>死代码</u>，而调用方自己又写了一份</h2>
     * <p>初稿里 {@code ResourceQueryService} 有一个私有的 {@code requireVersion}，
     * 而本方法<strong>没有任何调用方</strong> —— 于是「同一个规则两份实现」
     * 且其中一份<strong>不带 {@code data}</strong>，
     * 结果是 {@code 04-api-contract} §四承诺的「409 的 {@code data} 带 {@code version}」
     * <strong>实际不成立</strong>，而前端只能整页重载、无法就地重试。
     * <p>⚠️ 这类缺陷<strong>不报错</strong>：编译通过、测试全绿、
     * 只在「两个人同时确认不同项目」时才表现为「刷新一下就好了」。
     * <p><strong>判据：同一规则只能有一处实现</strong>（{@code AGENTS.md} 硬约束 ②）。
     *
     * <h2>⚠️ 为什么没有 {@code status} 参数（与 M10 不同）</h2>
     * <p>M10 的 {@code ServerWriteSupport} 带 {@code status}，因为
     * {@code Server} 有 {@code onlineStatus}。而 M11 <strong>唯一的真聚合</strong>
     * {@code ResourceApplication} 只有 {@code projectId} / {@code confirmedAt}，
     * <strong>没有状态概念</strong>。
     * <p>照抄一个用不上的参数，会让冲突快照里恒出现一个 {@code null} 字段。
     *
     * @param expected 调用方给的版本（可为 {@code null}）
     * @param current  当前版本
     * @throws NexoraException 版本缺失或过期（409，{@code data} 带当前版本）
     */
    public void requireVersion(Long expected, long current) {
        if (expected == null) {
            throw new NexoraException(
                    ResourceErrorCode.RESOURCE_VERSION_CONFLICT, "缺少 version，无法安全更新");
        }
        if (expected != current) {
            throw concurrent(current);
        }
    }

    /**
     * 构造乐观锁冲突异常。
     *
     * @param currentVersion 服务端当前版本
     * @return 异常（409，{@code data} 带当前版本）
     */
    public NexoraException concurrent(long currentVersion) {
        return new NexoraException(
                ResourceErrorCode.RESOURCE_VERSION_CONFLICT,
                "资源已被他人修改，请刷新后重试",
                new ConflictSnapshot(currentVersion));
    }

    /**
     * 乐观锁冲突时带回的现状快照（**前端据此就地刷新**）。
     *
     * <p>⚠️ 形状与 {@code 04-api-contract} §四逐字一致：{@code {"version": 4}}。
     *
     * @param version 服务端当前版本
     */
    public record ConflictSnapshot(long version) {
    }
}
