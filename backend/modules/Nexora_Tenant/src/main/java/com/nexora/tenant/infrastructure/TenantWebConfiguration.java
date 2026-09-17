package com.nexora.tenant.infrastructure;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 租户模块 Web 层装配。
 *
 * <p>只注册本模块自己的拦截器，且路径限定在 {@code /api/v1/tenants/**}，
 * 不干扰其它模块的请求处理。
 */
@Configuration(proxyBeanMethods = false)
public class TenantWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    public TenantWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("tenant", moduleRegistry))
                .addPathPatterns("/api/v1/tenants/**");
    }
}
