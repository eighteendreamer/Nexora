package com.nexora.resource.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 资源模块的 Web 接线（只注册一个拦截器：{@link ModuleGuardInterceptor}）。
 *
 * <h2>⚠️ 为什么需要它（{@code O-53} 回填，2026-10-20）</h2>
 * <p>模块被停用（{@code nexora.modules.resource.enabled=false}）后：<b>读放行、写拒绝</b>
 * （{@code MODULE_DISABLED}）。本模块原先<b>没有注册</b>这个守卫 —— 后果是
 * 「停用」名不副实（写接口照常可用），而这件事<b>不报错、也没有任何现象</b>。
 *
 * <p>⚠️ 形状照 M14 的 {@code CiWebConfiguration}（同源，不是第二套实现）：
 * 路径范围<b>只限本模块前缀</b> —— 不写 {@code /api/v1/**}（那会「一个模块的启停影响所有人」）。
 */
@Configuration(value = "resourceWebConfiguration", proxyBeanMethods = false)
public class ResourceWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造。
     *
     * @param moduleRegistry 模块注册中心（Core）
     */
    public ResourceWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("resource", moduleRegistry))
                .addPathPatterns("/api/v1/resource*/**", "/api/v1/resources/**");
    }
}
