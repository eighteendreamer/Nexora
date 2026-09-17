package com.nexora.organization.infrastructure;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 企业组织模块 Web 层装配。
 *
 * <p>只注册本模块自己的拦截器，且路径限定在 {@code /api/v1/organizations/**}
 * 与 {@code /api/v1/invitations/**}，不干扰其它模块的请求处理。
 *
 * <p>两条前缀都必须注册：接受邀请的接口刻意不在企业前缀下
 * （设计决策 D28），若只注册前者，模块关闭期间仍能通过
 * {@code /api/v1/invitations/{token}/accept} 写入数据。
 */
@Configuration(proxyBeanMethods = false)
public class OrganizationWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    public OrganizationWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("organization", moduleRegistry))
                .addPathPatterns("/api/v1/organizations/**", "/api/v1/invitations/**");
    }
}
