package com.nexora.tenant.adapter.input.web;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.PermissionChecker;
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
 * <h2>⚠️⚠️ 平台级的判据：<u>两个条件同时成立</u></h2>
 * <ol>
 *   <li>会话租户是<strong>平台保留租户</strong>（{@code 0}）——
 *       依据 O-19：平台管理员是<strong>归属租户 0 的真实账号</strong>；<strong>或</strong></li>
 *   <li>当前会话<strong>持有平台级权限点</strong>（{@code tenant:platform:manage}，
 *       该点只在 {@code PLATFORM_ADMIN} 里注册）。</li>
 * </ol>
 *
 * <p>⚠️⚠️ <strong>第二条是 2026-10-23 补的，修一个我自己引入的回归</strong>：
 * 第一版只认「会话租户 = 0」。但会话里<strong>只存了租户、没存角色</strong>
 * （{@code TenantSession} 只写 {@code nexora.iam.tenantId}），
 * 于是「持有 {@code PLATFORM_ADMIN} 且归属非 0 租户」的会话被<strong>误判为租户级</strong> →
 * 平台管理员读不到自己租户的详情（{@code TenantApiIntegrationTest} 报 404）。
 *
 * <p>⚠️ 为什么用「会话租户 0」<strong>而不是</strong>「查角色」：
 * 跨租户的<strong>兜底</strong>不该依赖 M03 的角色模型（那会把 M01 的可用性绑到 M03 的配置上）。
 * 但反过来，<strong>只</strong>靠会话租户会让「平台管理员归属非 0 租户」这个合法形态失效 ——
 * 两个条件取「或」才是完整的判据。
 *
 * <h2>⚠️ 为什么放在 web 层而不是领域层</h2>
 * <p>「谁在调」是<strong>请求上下文</strong>的事实，不是领域事实：领域层收到的是
 * 一个已经确定的目标租户，它没有「调用者」这个概念。把判定放在入口，
 * 领域层就仍然是「按租户操作」的纯函数。
 *
 * <p>⚠️ 它是 <strong>Spring bean</strong>（与 M07/M08/M11/M19/M20 的 {@code *AccessGuard} 同形）——
 * 因为它要注入 {@code PermissionChecker}。原先写成静态工具类，就无法查平台级权限点。
 */
@org.springframework.stereotype.Component
public class TenantScopeGuard {

    /**
     * 平台级权限点：只有 {@code PLATFORM_ADMIN} 持有。
     *
     * <p>⚠️ 这里用<strong>字符串常量</strong>而不是从 M03 引用：
     * 权限点命名是<strong>平台级契约</strong>（实施文档 §13），M01 不该依赖 M03 的类。
     * 若 M03 改了它的注册，{@code TenantScopeGuardTest} 与集成测试会同时红。
     */
    public static final String PLATFORM_PERMISSION = "tenant:platform:manage";

    /**
     * 平台保留租户标识。
     *
     * <p>⚠️ 与 M03 的 {@code Role.PLATFORM_TENANT_ID} 是<strong>同一个事实</strong>，
     * 但 M01 不能依赖 M03（模块边界），所以在这里显式声明一次，并用 O-19 的结论钉住它的含义。
     */
    public static final long PLATFORM_TENANT_ID = 0L;

    private final PermissionChecker permissionChecker;

    /**
     * 构造。
     *
     * @param permissionChecker 权限检查端口（Core 暴露、M03 实现）
     */
    public TenantScopeGuard(PermissionChecker permissionChecker) {
        this.permissionChecker = permissionChecker;
    }

    /**
     * 当前调用者是否平台级。
     *
     * @return {@code true} = 会话租户是平台保留租户 <strong>或</strong> 持有平台级权限点
     */
    boolean isPlatform() {
        if (TenantContext.requireId() == PLATFORM_TENANT_ID) {
            return true;
        }
        // ⚠️ 只在「会话租户不是 0」时才查权限 —— 省一次查询，且语义更清楚
        return permissionChecker.hasPermission(PLATFORM_PERMISSION);
    }

    /**
     * 断言当前调用者可以操作目标租户。
     *
     * @param tenantId 路径里的目标租户
     * @throws NexoraException 跨租户（404，不是 403）
     */
    void requireAccessible(long tenantId) {
        long current = TenantContext.requireId();
        if (current == tenantId || isPlatform()) {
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
    boolean scopedToOwnTenant() {
        return !isPlatform();
    }
}
