package com.nexora.ai.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * AI 模块的 Web 接线（只注册一个拦截器：{@link ModuleGuardInterceptor}）。
 *
 * <h2>⚠️ 为什么需要它（{@code O-53} 的同一形状）</h2>
 * <p>模块被停用（{@code nexora.modules.ai.enabled=false}）后：<b>读放行、写拒绝</b>
 * （{@code MODULE_DISABLED}）。⚠️ 没有这个类，模块开关对 AI <b>完全无效</b> ——
 * 而且**不报错**：停用后照样能发起调用（照样花钱、照样发数据）。
 *
 * <p>⚠️ {@code ModuleGuardRegistrationTest} 用源码扫描守这条；本模块是它列出的模块之一
 * （新模块加入时该守卫会要求本类存在）。
 */
@Configuration(value = "aiWebConfiguration", proxyBeanMethods = false)
public class AiWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造。
     *
     * @param moduleRegistry 模块注册中心（Core）
     */
    public AiWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("ai", moduleRegistry))
                .addPathPatterns("/api/v1/ai/**");
    }
}
