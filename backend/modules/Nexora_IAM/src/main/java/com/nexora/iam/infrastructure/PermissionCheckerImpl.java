package com.nexora.iam.infrastructure;

import cn.dev33.satoken.stp.StpUtil;
import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.PermissionChecker;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.domain.event.PermissionDeniedEvent;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 权限判定实现（本模块唯一可信实现）。
 *
 * <p>实现 {@code Nexora_Core} 的 {@link PermissionChecker} 端口，使核心模块与各业务模块
 * 都不感知角色与权限的存储细节（{@code 01-module-design.md} §4.3）。
 *
 * <p>判定链路（{@code 01-module-design.md} §8.4）：
 * <pre>
 *   当前登录用户（Sa-Token）
 *     → 当前租户（TenantContext）+ 当前企业（OrganizationContext）
 *     → EffectivePermissionResolver 展开有效权限集合（含角色继承）
 *     → 命中则放行
 * </pre>
 *
 * <p><strong>权限拒绝的审计埋点只有这一处</strong>（{@code 05-permission-matrix.md} §7）：
 * 业务模块不得自行再写一套拒绝审计，避免「同一规则两套实现」。
 *
 * <p>未登录时一律判定为无权限——不放行任何需要权限的操作。
 */
@Component
public class PermissionCheckerImpl implements PermissionChecker {

    private static final Logger log = LoggerFactory.getLogger(PermissionCheckerImpl.class);

    private final EffectivePermissionResolver effectivePermissionResolver;
    private final ApplicationEventPublisher eventPublisher;

    public PermissionCheckerImpl(
            EffectivePermissionResolver effectivePermissionResolver,
            ApplicationEventPublisher eventPublisher) {
        this.effectivePermissionResolver = effectivePermissionResolver;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public boolean hasPermission(String permission) {
        Long userId = currentUserId();
        if (userId == null) {
            return false;
        }
        long tenantId = TenantContext.requireId();
        long organizationId = OrganizationContext.get();
        Set<String> effective =
                effectivePermissionResolver.resolve(tenantId, userId, organizationId);
        return effective.contains(permission);
    }

    /**
     * 断言具备权限，否则发审计事件并抛出 {@code FORBIDDEN}。
     *
     * <p>覆盖默认实现以插入审计埋点——这是本模块相对 Core 默认行为唯一增加的动作。
     *
     * @param permission 权限标识
     * @throws NexoraException 缺少权限
     */
    @Override
    public void require(String permission) {
        if (hasPermission(permission)) {
            return;
        }
        publishDenied(permission);
        throw new NexoraException(ErrorCode.FORBIDDEN, "缺少权限 " + permission);
    }

    /**
     * 解析当前登录用户标识。
     *
     * @return 用户标识；未登录返回 {@code null}
     */
    private Long currentUserId() {
        Object loginId = StpUtil.getLoginIdDefaultNull();
        if (loginId == null) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(loginId));
        } catch (NumberFormatException ex) {
            log.warn("登录标识不是合法的主键，判定为未登录：{}", loginId);
            return null;
        }
    }

    private void publishDenied(String permission) {
        Long userId = currentUserId();
        // 未登录或缺少租户上下文时对应字段为 null——拒绝才是主结果，不因此阻断
        Long tenantId = parseTenantIdOrNull(TenantContext.get());
        eventPublisher.publishEvent(PermissionDeniedEvent.of(tenantId, userId, permission));
    }

    private static Long parseTenantIdOrNull(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(tenantId);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
