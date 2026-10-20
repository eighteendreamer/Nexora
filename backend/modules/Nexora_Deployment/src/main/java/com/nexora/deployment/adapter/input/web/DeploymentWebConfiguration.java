package com.nexora.deployment.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 部署模块的 Web 接线（只注册一个拦截器：{@link ModuleGuardInterceptor}）。
 *
 * <h2>⚠️ 为什么需要它（{@code O-53} 回填，2026-10-20）</h2>
 * <p>模块被停用（{@code nexora.modules.deployment.enabled=false}）后：<b>读放行、写拒绝</b>
 * （{@code MODULE_DISABLED}）。⚠️ 本模块原先没有注册 —— 是
 * {@code ModuleGuardRegistrationTest} 把本模块列出来才发现的
 * （该守卫的注释里原本只登记了 M10–M17，实际漏的还有 M09/M15/M16/M18）。
 *
 * <p>⚠️ 形状照 M14 的 {@code CiWebConfiguration}：路径范围<b>只限本模块前缀</b>。
 */
@Configuration(value = "deploymentWebConfiguration", proxyBeanMethods = false)
public class DeploymentWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造。
     *
     * @param moduleRegistry 模块注册中心（Core）
     */
    public DeploymentWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("deployment", moduleRegistry))
                .addPathPatterns("/api/v1/deployment/**");
    }
}
