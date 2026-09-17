package com.nexora.core.module;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 模块启停守卫（平台统一实现）。
 *
 * <p>对应实施文档 §4.3 与 {@code 01-module-design.md}：模块被禁用
 * （{@code nexora.modules.<模块名>.enabled=false}）后——
 * <ul>
 *   <li><strong>读操作放行</strong>：已登录用户仍能查看已有数据，不会因为运维关掉
 *       某个模块就直接报错，也才能查清「为什么写不进去」；</li>
 *   <li><strong>写操作拒绝</strong>：返回 {@code MODULE_DISABLED}，
 *       防止模块关闭期间继续产生数据变更。</li>
 * </ul>
 * 禁用不删除任何数据，重新启用后立即恢复写入能力。
 *
 * <p><strong>为什么放在 Core</strong>：这段判定是<strong>平台级的启停语义</strong>，
 * 而不是某个模块的业务规则——拒绝码取自平台通用错误码
 * {@link ErrorCode#MODULE_DISABLED}，「哪些方法算写操作」也必须是全平台一套口径。
 * 各模块各写一份，闸门就会随抄写次数走样（例如某一份把 {@code DELETE} 漏出白名单），
 * 而这类缺陷不会在任何单模块测试里暴露。Nexora_Tenant（M01）、Nexora_Organization（M02）、
 * Nexora_IAM（M03）与 Nexora_System（M04）曾各持一份仅模块短名不同的同构实现，
 * 上提后副本已删除。
 *
 * <p><strong>模块短名由调用方传入</strong>：上提到 Core 后不能再假定某一个值。
 * 之所以不做「从请求路径前缀推导模块名」这种隐式处理：URL 前缀与
 * {@code nexora.modules} 的配置键是两套命名空间（例如邀请接口挂在
 * {@code /api/v1/invitations/**} 下却属于 organization 模块），推导会在
 * 这类偏离约定的路径上静默用错模块，而错误表现为「关掉 A 却拦住了 B」，
 * 排查成本很高。显式传参让每个注册点的归属一眼可查。
 *
 * <p><strong>路径范围由注册方决定</strong>：本类不自己决定拦截哪些 URL。
 * 注册方必须把范围限定在本模块的 API 前缀上——若注册到 {@code /api/v1/**}，
 * 停用任一模块都会把其它模块的写操作一并拒掉，那是「一个模块的启停影响所有人」，
 * 与实施文档 §4.3 的模块隔离原则相悖。
 */
public class ModuleGuardInterceptor implements HandlerInterceptor {

    private final String moduleName;
    private final ModuleRegistry moduleRegistry;

    /**
     * 构造守卫。
     *
     * @param moduleName     模块短名，需与 {@code nexora.modules} 下的配置键一致
     * @param moduleRegistry 模块注册中心
     */
    public ModuleGuardInterceptor(String moduleName, ModuleRegistry moduleRegistry) {
        this.moduleName = moduleName;
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (moduleRegistry.isEnabled(moduleName) || !isWriteRequest(request)) {
            return true;
        }
        throw new NexoraException(
                ErrorCode.MODULE_DISABLED,
                "模块 " + moduleName + " 当前已禁用，拒绝写操作：" + request.getMethod()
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
