package com.nexora.notification.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.notification.domain.NotificationErrorCode;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 写操作的共享支持（审计 / 事件 / 乐观锁）（{@code 01-module-design.md} §一）。
 *
 * <p>与 M08/M09/M10/M11/M19 的 {@code *WriteSupport} 同形。
 *
 * <h2>⚠️ 乐观锁冲突的<u>唯一定义处</u></h2>
 * <p>M11 踩过这条：它的 {@code requireVersion} 曾经是<strong>死代码</strong>，
 * 而调用方自己又写了一份（不带 {@code data}），于是契约承诺的「409 的 {@code data}
 * 带 version」<strong>实际不成立</strong>，而<strong>编译通过、测试全绿</strong>。
 *
 * <blockquote>
 * ⚠️ <strong>判据：同一规则只能有一处实现</strong>（AGENTS.md 硬约束 ②）。
 * </blockquote>
 *
 * <h2>⚠️ 审计与投递日志<u>不是</u>一回事（{@code 01} D106）</h2>
 * <p>本类的 {@code audit} 只记<strong>「人做了什么配置变更 / 发起」</strong>；
 * <strong>重试不进审计</strong> —— 一次失败 3 次重试会留 4 条「某人发了通知」，
 * 那是<strong>投递日志</strong>该回答的问题。
 */
@Component
public class NotificationWriteSupport {

    /** 审计资源类型。 */
    public static final String RESOURCE_TYPE = "notification";

    /** 审计动作：接收一条通知（发起）。 */
    public static final String ACTION_SEND = "notification.send";

    /** 审计动作：模板变更。 */
    public static final String ACTION_TEMPLATE_CHANGE = "notification.template.change";

    /** 审计动作：工作流变更。 */
    public static final String ACTION_WORKFLOW_CHANGE = "notification.workflow.change";

    /** 审计动作：Provider 变更（⚠️ <strong>高危</strong> —— 改投递目标）。 */
    public static final String ACTION_PROVIDER_CHANGE = "notification.provider.change";

    /** 审计动作：偏好变更（⚠️ 改的是**自己**的，因此不是高危）。 */
    public static final String ACTION_PREFERENCE_CHANGE = "notification.preference.change";

    private final AuditEventPublisher auditPublisher;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 构造。
     *
     * @param auditPublisher 审计发布端口（Core）
     * @param eventPublisher Spring 事件发布器
     */
    public NotificationWriteSupport(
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
     * <p>⚠️ {@code detail} <strong>不得</strong>写：收件人邮箱/手机号（PII）、
     * 渲染后的正文（可能含业务敏感内容）、凭据引用（等于告诉攻击者「去哪里取」）。
     *
     * @param resourceId 资源标识（如通知 id / 模板 id）
     * @param action     动作名（<strong>用本类的常量</strong>）
     * @param highRisk   是否高危
     * @param detail     详情（已脱敏）
     */
    public void audit(long resourceId, String action, boolean highRisk, String detail) {
        CommandSupport.audit(
                auditPublisher, RESOURCE_TYPE, action, String.valueOf(resourceId), highRisk, detail);
    }

    /**
     * 乐观锁版本校验（<strong>冲突异常的唯一定义处</strong>）。
     *
     * <p>⚠️ 冲突异常的 {@code data} 必须带当前版本，前端才能就地重试而不是整页重载。
     *
     * @param expected 客户端持有的版本；{@code null} 表示未提供 → 400（<strong>不是 409</strong>）
     * @param current  库里的当前版本
     * @throws NexoraException 未提供版本（400）或版本不匹配（409）
     */
    public void requireVersion(Long expected, long current) {
        if (expected == null) {
            // ⚠️ 缺 version 是**请求不合法**（400），不是并发冲突（409）——
            //    平台对「必填参数缺失」的统一规则（MEMORY.md 2.19）
            throw new NexoraException(
                    NotificationErrorCode.NOTIFICATION_CONTENT_INVALID,
                    "缺少 version 参数，无法安全地更新");
        }
        if (expected != current) {
            throw concurrent(current);
        }
    }

    /**
     * 构造并发冲突异常。
     *
     * <p>⚠️ <strong>它是冲突异常的唯一构造点</strong> —— 调用方不要自己 {@code new}，
     * 否则「409 的 {@code data} 带 version」这条承诺会在某一处漏掉（M11 踩过）。
     *
     * @param currentVersion 库里的当前版本
     * @return 异常
     */
    public NexoraException concurrent(long currentVersion) {
        return new NexoraException(
                NotificationErrorCode.NOTIFICATION_VERSION_CONFLICT,
                "记录已被他人修改，请刷新后重试",
                new ConflictSnapshot(currentVersion));
    }

    /**
     * 冲突快照（放进 409 的 {@code data}）。
     *
     * @param version 库里的当前版本
     */
    public record ConflictSnapshot(long version) {
    }
}
