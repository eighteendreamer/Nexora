package com.nexora.tenant.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.tenant.domain.TenantErrorCode;

/**
 * 租户作用域守卫：<strong>平台级调用者可以跨租户，租户级调用者只能碰自己的租户</strong>。
 *
 * <h2>⚠️⚠️ 为什么需要它（2026-10-22 跨租户冒烟实测）</h2>
 * <p>M01 的租户管理接口都形如 {@code /api/v1/tenants/{tenantId}/...}，而
 * <strong>路径里的 {@code tenantId} 被直接当成操作目标</strong>，没有和会话租户比对。
 * 而 {@code tenant:view} / {@code tenant:setting:update} / {@code tenant:disable}
 * 这些权限点<strong>租户所有者都持有</strong> —— 于是：
 *
 * <blockquote>
 * A 租户的所有者，一个请求就把 B 租户<strong>停用</strong>了（{@code POST /tenants/{B}/disable} → 200），
 * 还能读 B 的配置、写 B 的开关、列出<strong>全部</strong>租户。
 * </blockquote>
 *
 * <p>这不是「少了一个权限点」（权限点是有的，而且是对的）——
 * 缺的是<strong>作用域判定</strong>：同一个权限点在「自己的租户」与「别人的租户」上含义完全不同。
 *
 * <h2>判定口径</h2>
 * <ul>
 *   <li><strong>平台级</strong>（会话租户 = {@value #PLATFORM_TENANT_ID}）：可以跨租户。
 *       依据是 O-19 的结论 —— 平台管理员是<strong>归属租户 0 的真实账号</strong>，
 *       所以「会话租户是 0」就等价于「这是平台级调用」，不必再查角色（M01 也不该依赖 M03 的角色模型）。</li>
 *   <li><strong>租户级</strong>：{@code pathTenantId} 必须等于会话租户，否则
 *       <strong>404 而不是 403</strong> —— 403 等于告诉对方「这个 id 是存在的」（`MEMORY.md` 4.8）。</li>
 * </ul>
 *
 * <h2>⚠️ 为什么放在 web 层而不是领域层</h2>
 * <p>「谁在调」是<strong>请求上下文</strong>的事实，不是领域事实：领域层收到的是
 * 一个已经确定的目标租户，它没有「调用者」这个概念。把判定放在入口，
 * 领域层就仍然是「按租户操作」的纯函数。
 */
final class TenantScopeGuard {

    /**
     * 平台保留租户标识。
     *
     * <p>⚠️ 与 M03 的 {@code Role.PLATFORM_TENANT_ID} 是<strong>同一个事实</strong>，
     * 但 M01 不能依赖 M03（模块边界），所以在这里显式声明一次，并用 O-19 的结论钉住它的含义。
     */
    static final long PLATFORM_TENANT_ID = 0L;

    private TenantScopeGuard() {
    }

    /**
     * 当前调用者是否平台级。
     *
     * @return {@code true} = 会话租户是平台保留租户
     */
    static boolean isPlatform() {
        return TenantContext.requireId() == PLATFORM_TENANT_ID;
    }

    /**
     * 断言当前调用者可以操作目标租户。
     *
     * @param tenantId 路径里的目标租户
     * @throws NexoraException 跨租户（404，不是 403）
     */
    static void requireAccessible(long tenantId) {
        long current = TenantContext.requireId();
        if (current == PLATFORM_TENANT_ID || current == tenantId) {
            return;
        }
        throw new NexoraException(
                TenantErrorCode.TENANT_NOT_FOUND,
                "租户不存在：" + tenantId);
    }

    /**
     * 当前调用者是否只能看自己的租户（用于列表过滤）。
     *
     * @return {@code true} = 非平台级
     */
    static boolean scopedToOwnTenant() {
        return !isPlatform();
    }
}
