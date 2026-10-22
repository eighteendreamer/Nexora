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

    @AfterEach
    void clearContext() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("平台级（会话租户 0）可以操作任意租户")
    void 平台级可跨租户() {
        TenantContext.set(String.valueOf(PLATFORM));

        TenantScopeGuard.requireAccessible(TENANT_B);

        assertThat(TenantScopeGuard.isPlatform()).isTrue();
        assertThat(TenantScopeGuard.scopedToOwnTenant()).isFalse();
    }

    @Test
    @DisplayName("租户级操作自己的租户 → 放行")
    void 租户级同租户放行() {
        TenantContext.set(String.valueOf(TENANT_A));

        TenantScopeGuard.requireAccessible(TENANT_A);

        assertThat(TenantScopeGuard.isPlatform()).isFalse();
        assertThat(TenantScopeGuard.scopedToOwnTenant()).isTrue();
    }

    @Test
    @DisplayName("⚠️ 租户级跨租户 → 404 TENANT_NOT_FOUND（不是 403、不是放行）")
    void 租户级跨租户被拒() {
        TenantContext.set(String.valueOf(TENANT_A));

        NexoraException error = catchThrowableOfType(
                () -> TenantScopeGuard.requireAccessible(TENANT_B), NexoraException.class);

        assertThat(error).as("跨租户必须被拒 —— 否则 A 能停用 B").isNotNull();
        assertThat(error.getErrorCode().code()).isEqualTo("TENANT_NOT_FOUND");
        assertThat(error.getErrorCode().httpStatus().value())
                .as("404 而不是 403：403 等于确认「这个 id 存在」")
                .isEqualTo(404);
    }
}
