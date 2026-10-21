package com.nexora.billing.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 计费模块的 Web 接线（只注册一个拦截器：{@link ModuleGuardInterceptor}）。
 *
 * <h2>⚠️ 为什么需要它（{@code O-53} 回填的同一形状）</h2>
 * <p>模块被停用（{@code nexora.modules.billing.enabled=false}）后：<b>读放行、写拒绝</b>
 * （{@code MODULE_DISABLED}）。⚠️ 没有这个类，模块开关对计费<b>完全无效</b> ——
 * 而且<b>不报错</b>：停用后照样能出账、能确认收款。
 *
 * <p>⚠️ {@code ModuleGuardRegistrationTest} 用源码扫描守这条（Spring 上下文里
 * 「谁没注册」是不可见的），本模块是它列出的 10 个模块之一。
 *
 * <p>⚠️ 形状照 M14 / M18：路径范围<b>只限本模块前缀</b>。
 */
@Configuration(value = "billingWebConfiguration", proxyBeanMethods = false)
public class BillingWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造。
     *
     * @param moduleRegistry 模块注册中心（Core）
     */
    public BillingWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("billing", moduleRegistry))
                .addPathPatterns("/api/v1/billing/**");
    }
}
