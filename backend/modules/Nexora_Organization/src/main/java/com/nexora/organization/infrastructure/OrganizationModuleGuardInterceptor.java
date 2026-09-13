package com.nexora.organization.infrastructure;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.module.ModuleRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 企业组织模块启停守卫。
 *
 * <p>对应设计文档 {@code 01-module-design.md} §7 与实施文档 §4.3。
 * 模块被禁用（{@code nexora.modules.organization.enabled=false}）后：
 * <ul>
 *   <li><strong>读操作放行</strong>——已登录用户仍能查看组织结构，
 *       不会因为运维关掉模块就直接报错，避免体验断裂</li>
 *   <li><strong>写操作拒绝</strong>——返回 {@code MODULE_DISABLED}，
 *       防止在模块关闭期间继续产生数据变更</li>
 * </ul>
 *
 * <p>禁用不删除任何数据，重新启用后立即恢复写入能力。
 */
public class OrganizationModuleGuardInterceptor implements HandlerInterceptor {

    /** 模块短名，需与 {@code nexora.modules} 下的配置键一致。 */
    public static final String MODULE_NAME = "organization";

    private final ModuleRegistry moduleRegistry;

    public OrganizationModuleGuardInterceptor(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (moduleRegistry.isEnabled(MODULE_NAME) || !isWriteRequest(request)) {
            return true;
        }
        throw new NexoraException(
                ErrorCode.MODULE_DISABLED,
                "模块 " + MODULE_NAME + " 当前已禁用，拒绝写操作：" + request.getMethod()
                        + " " + request.getRequestURI());
    }

    /**
     * 判断是否为写操作。
     *
     * <p>采用「非安全方法即写操作」的判定：GET / HEAD / OPTIONS / TRACE 为只读，
     * 其余一律视为写操作。用白名单而非黑名单，避免新增 HTTP 方法时漏判。
     *
     * @param request 当前请求
     * @return 是写操作返回 true
     */
    private boolean isWriteRequest(HttpServletRequest request) {
        String method = request.getMethod();
        return !("GET".equals(method)
                || "HEAD".equals(method)
                || "OPTIONS".equals(method)
                || "TRACE".equals(method));
    }
}
