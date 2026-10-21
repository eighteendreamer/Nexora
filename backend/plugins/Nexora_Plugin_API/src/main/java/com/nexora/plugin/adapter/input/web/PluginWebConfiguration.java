package com.nexora.plugin.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 插件模块的 Web 接线（只注册一个拦截器：{@link ModuleGuardInterceptor}）。
 *
 * <h2>⚠️ 为什么需要它（{@code O-53} 的同一形状）</h2>
 * <p>模块被停用（{@code nexora.modules.plugin.enabled=false}）后：<b>读放行、写拒绝</b>。
 * ⚠️ 没有这个类，模块开关对插件登记<b>完全无效</b>，而且**不报错**。
 *
 * <p>⚠️ {@code ModuleGuardRegistrationTest} 用源码扫描守这条（Spring 上下文里
 * 「谁没注册」是不可见的）。
 *
 * <p>⚠️ 路径前缀是 {@code /api/v1/plugins/**}（复数）——
 * 与模块短名 {@code plugin}（单数）不同，别照抄。
 */
@Configuration(value = "pluginWebConfiguration", proxyBeanMethods = false)
public class PluginWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造。
     *
     * @param moduleRegistry 模块注册中心（Core）
     */
    public PluginWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("plugin", moduleRegistry))
                .addPathPatterns("/api/v1/plugins/**");
    }
}
