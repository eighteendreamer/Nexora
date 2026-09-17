package com.nexora.system.adapter.input.web;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.module.ModuleRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * System 模块启停守卫。
 *
 * <p>对应实施文档 §4.3 与 {@code 01-module-design.md} §2.2「谁被关掉谁负责拒绝」。
 * 模块被禁用（{@code nexora.modules.system.enabled=false}）后：
 * <ul>
 *   <li><strong>读操作放行</strong>——运维关掉模块后仍需能查看当前状态，
 *       否则连「为什么写不进去」都查不了；</li>
 *   <li><strong>写操作拒绝</strong>——返回 {@code MODULE_DISABLED}，
 *       防止在模块关闭期间继续产生元数据变更。</li>
 * </ul>
 *
 * <p>禁用不删除任何数据，重新启用后立即恢复写入能力。
 *
 * <p><strong>与 M03 的 {@code IamModuleGuardInterceptor} 逻辑重复，待上提到 Core</strong>：
 * M01/M02/M03 各自持有一份仅模块短名不同的同构实现，本类是第四份。
 * 上提为 Core 的通用 {@code ModuleGuardInterceptor(moduleName)} 后本类可删除。
 */
public class SystemModuleGuardInterceptor implements HandlerInterceptor {

    /** 模块短名，需与 {@code nexora.modules} 下的配置键一致。 */
    public static final String MODULE_NAME = "system";

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造拦截器。
     *
     * @param moduleRegistry 模块注册中心
     */
    public SystemModuleGuardInterceptor(ModuleRegistry moduleRegistry) {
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
     * @return 是写操作返回 {@code true}
     */
    private boolean isWriteRequest(HttpServletRequest request) {
        String method = request.getMethod();
        return !("GET".equals(method)
                || "HEAD".equals(method)
                || "OPTIONS".equals(method)
                || "TRACE".equals(method));
    }
}
