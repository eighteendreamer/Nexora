package com.nexora.iam.infrastructure;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import com.nexora.core.security.PermissionChecker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * IAM 模块 Web 层装配。
 *
 * <p>注册三类拦截器：
 * <ol>
 *   <li>{@link ModuleGuardInterceptor}——模块启停守卫，路径限定本模块 API；</li>
 *   <li>{@link OrganizationContextInterceptor}——企业上下文解析，路径为
 *       {@code /api/v1/**}：权限判定可能发生在任何模块的接口上，而企业维度体现在
 *       M02 的 URL 里，因此必须全前缀生效；它只在路径命中
 *       {@code /organizations/{id}} 时才写入上下文，对其它路径无副作用；</li>
 *   <li>{@link RequiresPermissionInterceptor}——声明式权限拦截，
 *       <strong>由配置开关控制，默认关闭</strong>。</li>
 * </ol>
 *
 * <p><strong>为什么权限拦截默认关闭</strong>：M01/M02 的接口都已标注
 * {@code @RequiresPermission}，但当前尚无登录流程，其接口集成测试也不带登录态。
 * 一旦默认启用，这些既有接口会全部返回 403，等于用一个未完成的前置条件
 * 破坏已交付的功能。因此本模块把「机制」与「启用」分离：
 * 机制已实现且可测，待登录链路端到端接通（前端登录页 + 各模块测试补登录态）后
 * 把 {@code nexora.iam.permission-enforcement-enabled} 置为 {@code true} 即可。
 */
@Configuration(proxyBeanMethods = false)
public class IamWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;
    private final PermissionChecker permissionChecker;
    private final boolean permissionEnforcementEnabled;

    public IamWebConfiguration(
            ModuleRegistry moduleRegistry,
            PermissionChecker permissionChecker,
            @Value("${nexora.iam.permission-enforcement-enabled:false}")
                    boolean permissionEnforcementEnabled) {
        this.moduleRegistry = moduleRegistry;
        this.permissionChecker = permissionChecker;
        this.permissionEnforcementEnabled = permissionEnforcementEnabled;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("iam", moduleRegistry))
                .addPathPatterns("/api/v1/iam/**");

        registry.addInterceptor(new OrganizationContextInterceptor())
                .addPathPatterns("/api/v1/**");

        if (permissionEnforcementEnabled) {
            registry.addInterceptor(new RequiresPermissionInterceptor(permissionChecker))
                    .addPathPatterns("/api/v1/**");
        }
    }
}
