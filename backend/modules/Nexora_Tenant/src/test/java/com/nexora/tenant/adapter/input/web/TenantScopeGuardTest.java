package com.nexora.tenant.adapter.input.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link TenantScopeGuard} 的判定表。
 *
 * <h2>⚠️⚠️ 它守的是一次真实越权（2026-10-22 跨租户冒烟实测）</h2>
 * <p>现场：A 租户的所有者（只持有租户级角色）发出
 * {@code POST /api/v1/tenants/{B}/disable} → <strong>200</strong>，
 * 库里的 B 立刻变成 {@code DISABLED}。同一形态还能读 B 的配置、写 B 的开关、列出<strong>全部</strong>租户。
 *
 * <p>根因不是「缺权限点」（{@code tenant:disable} 是有的、也是对的），
 * 而是<strong>缺作用域判定</strong>：同一个权限点在「自己的租户」和「别人的租户」上含义完全不同。
 *
 * <p>⚠️ 判定口径：会话租户 = {@code 0} 视为平台级（O-19：平台管理员是归属租户 0 的真实账号）；
 * 其余调用者只能操作自己的租户，跨租户一律 <strong>404</strong> 而不是 403 ——
 * 403 等于告诉对方「这个 id 是存在的」。
 */
class TenantScopeGuardTest {

    private static final long PLATFORM = 0L;
    private static final long TENANT_A = 1L;
    private static final long TENANT_B = 2L;

    /** 会话是否持有平台级权限点（由用例按需切换）。 */
    private boolean platformPermissionGranted;

    /** 守卫（注入一个可切换的权限检查桩）。 */
    private final TenantScopeGuard guard = new TenantScopeGuard(
            permission -> platformPermissionGranted);

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("平台级（会话租户 0）可以操作任意租户")
    void 平台级可跨租户() {
        TenantContext.set(String.valueOf(PLATFORM));

        guard.requireAccessible(TENANT_B);

        assertThat(guard.isPlatform()).isTrue();
        assertThat(guard.scopedToOwnTenant()).isFalse();
    }

    @Test
    @DisplayName("租户级操作自己的租户 → 放行")
    void 租户级同租户放行() {
        TenantContext.set(String.valueOf(TENANT_A));

        guard.requireAccessible(TENANT_A);

        assertThat(guard.isPlatform()).isFalse();
        assertThat(guard.scopedToOwnTenant()).isTrue();
    }

    @Test
    @DisplayName("⚠️ 租户级跨租户 → 404 TENANT_NOT_FOUND（不是 403、不是放行）")
    void 租户级跨租户被拒() {
        TenantContext.set(String.valueOf(TENANT_A));

        NexoraException error = catchThrowableOfType(
                () -> guard.requireAccessible(TENANT_B), NexoraException.class);

        assertThat(error).as("跨租户必须被拒 —— 否则 A 能停用 B").isNotNull();
        assertThat(error.getErrorCode().code()).isEqualTo("TENANT_NOT_FOUND");
        assertThat(error.getErrorCode().httpStatus().value())
                .as("404 而不是 403：403 等于确认「这个 id 存在」")
                .isEqualTo(404);
    }

    @Test
    @DisplayName("⚠️⚠️ 会话租户非 0 但持有平台级权限点 → 放行（2026-10-23 回归修复）")
    void 持有平台权限点的租户级会话可跨租户() {
        // 现场：会话里**只存了租户、没存角色**（TenantSession 只写 nexora.iam.tenantId），
        // 所以「持有 PLATFORM_ADMIN 且归属非 0 租户」的会话在第一版判据下被误判为租户级 →
        // 平台管理员读不到自己租户的详情（TenantApiIntegrationTest 报 404）。
        TenantContext.set(String.valueOf(TENANT_A));
        platformPermissionGranted = true;

        guard.requireAccessible(TENANT_B);

        assertThat(guard.isPlatform()).isTrue();
        assertThat(guard.scopedToOwnTenant()).isFalse();
    }

    @Test
    @DisplayName("⚠️ 租户所有者（无平台权限点、租户非 0）仍不得跨租户")
    void 无平台权限点仍被拦() {
        TenantContext.set(String.valueOf(TENANT_A));
        platformPermissionGranted = false;

        NexoraException error = catchThrowableOfType(
                () -> guard.requireAccessible(TENANT_B), NexoraException.class);

        assertThat(error).as("放开平台级不能把租户级也一起放开").isNotNull();
        assertThat(error.getErrorCode().code()).isEqualTo("TENANT_NOT_FOUND");
    }
}
