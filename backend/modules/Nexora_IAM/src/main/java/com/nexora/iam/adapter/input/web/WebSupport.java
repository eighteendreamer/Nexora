package com.nexora.iam.adapter.input.web;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;

/**
 * IAM Web 层公共支撑。
 *
 * <p>集中两件每个控制器都要做的事，避免在 5 个控制器里各写一份：
 * <ol>
 *   <li>解析当前登录用户标识（数值型）；</li>
 *   <li>读取租户标识。</li>
 * </ol>
 *
 * <p><strong>租户标识只读 {@link TenantContext}，不再自己解析 {@code X-Tenant-Id}</strong>：
 * 请求头的解析由 {@code TenantContextInterceptor} 在 {@code preHandle} 完成，
 * 本类只是消费方。此前这里是第二份实现（先上下文、再请求头），与拦截器分叉的后果是
 * 「登录接口能用、登录后的接口全废」（{@code docs/OPEN-DECISIONS.md} O-18）。
 * 同一规则只能有一个可信实现——需要租户时问上下文，不要问请求头。
 */
final class WebSupport {

    private WebSupport() {
    }

    /**
     * 解析当前登录用户标识。
     *
     * @return 用户标识
     * @throws NexoraException 未登录或标识非法
     */
    static long currentUserId() {
        Object loginId = StpUtil.getLoginIdDefaultNull();
        if (loginId == null) {
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "未登录或登录已失效");
        }
        try {
            return Long.parseLong(String.valueOf(loginId));
        } catch (NumberFormatException ex) {
            throw new NexoraException(ErrorCode.UNAUTHORIZED, "登录标识不是合法的主键");
        }
    }

    /**
     * 读取当前租户标识。
     *
     * <p>取值来源是 {@code TenantContextInterceptor} 写入的上下文，而拦截器
     * <strong>优先从会话推导</strong>（O-1，2026-09-26 起）、无会话时回落 {@code X-Tenant-Id}。
     * 因此本方法在登录之后不再依赖请求头——前端已不再为常规请求维护该头。
     * 登录接口仍需要它：那一刻还没有会话，租户只能来自请求头。
     *
     * @return 租户标识
     * @throws NexoraException 无租户上下文或标识不是合法主键
     */
    static long resolveTenantId() {
        return TenantContext.requireId();
    }
}
