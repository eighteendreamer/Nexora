package com.nexora.audit.domain.service;

import com.nexora.audit.domain.model.ActorType;
import com.nexora.audit.domain.model.AuditCallContext;

/**
 * 操作人解析（领域服务）。
 *
 * <p>解析顺序（{@code 02-domain-model.md} §6.2）：
 * <pre>
 * 1. AuditEvent.operatorId 非空      → 用它，actorType = USER
 * 2. 会话中的操作人（非占位值）        → 用它，actorType = USER
 * 3. 在 HTTP 请求内但无登录态          → actorType = ANONYMOUS，operatorId = null
 * 4. 不在 HTTP 请求内（应用进程内）     → actorType = SYSTEM，operatorId = null
 * </pre>
 *
 * <p><strong>第 1 步优先于第 2 步是本类最容易写错的地方</strong>：
 * 异步场景下（事件在另一个线程被处理）会话解析读到的是<strong>处理线程</strong>的身份，
 * 而不是<strong>发起动作的人</strong>。这个顺序搞反会产生「操作人张冠李戴」的审计，
 * 而这种错误在测试里几乎不可见——都有值，只是值不对。
 *
 * <p><strong>为什么不把「事件带 operatorId」判为 AGENT</strong>：
 * {@code ActorType.AGENT} 的判定依据是「标识来自网关侧认证结果」，
 * 而 {@code AuditEvent} 的载荷里没有这个信号（M10 Server 未交付，
 * 10-open-questions Q13）。用「有没有 operatorId」去推断 AGENT 会
 * 把任何显式传操作人的调用方误判成 Agent。第一阶段该取值未启用。
 */
public final class ActorResolver {

    /** 未登录时的占位操作人（与 Core 的 {@code CurrentOperatorResolver.ANONYMOUS} 一致）。 */
    public static final String ANONYMOUS_PLACEHOLDER = "anonymous";

    private ActorResolver() {
    }

    /**
     * 操作人解析结果。
     *
     * @param type       主体类型
     * @param operatorId 操作人标识；{@code SYSTEM} / {@code ANONYMOUS} 为 {@code null}
     */
    public record Actor(ActorType type, String operatorId) {
    }

    /**
     * 解析操作人。
     *
     * @param eventOperatorId 事件自带的操作人，可空
     * @param context         运行期上下文，可空
     * @return 解析结果
     */
    public static Actor resolve(String eventOperatorId, AuditCallContext context) {
        if (notBlank(eventOperatorId)) {
            return new Actor(ActorType.USER, eventOperatorId.trim());
        }
        String sessionOperatorId = context == null ? null : context.sessionOperatorId();
        if (notBlank(sessionOperatorId) && !ANONYMOUS_PLACEHOLDER.equals(sessionOperatorId)) {
            return new Actor(ActorType.USER, sessionOperatorId.trim());
        }
        boolean insideHttpRequest = context != null && context.insideHttpRequest();
        // 请求内但无登录态 = 「有人以未认证身份访问」（登录失败、未登录的权限拒绝）
        // 请求外 = 「应用自己做的」（启动初始化器、定时任务）
        // 两者都没有操作人，但安全含义完全不同，不能合并
        return insideHttpRequest
                ? new Actor(ActorType.ANONYMOUS, null)
                : new Actor(ActorType.SYSTEM, null);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
