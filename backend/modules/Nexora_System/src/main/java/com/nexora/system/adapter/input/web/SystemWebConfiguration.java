package com.nexora.system.adapter.input.web;

import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * System 模块 Web 层装配。
 *
 * <p>只注册一个拦截器：{@link SystemModuleGuardInterceptor}——本模块被停用后
 * 拒绝写操作（返回 {@code MODULE_DISABLED}），读操作照常放行。
 *
 * <p><strong>路径限定 {@code /api/v1/system/**}</strong>：守卫只对本模块的接口生效。
 * 若注册到 {@code /api/v1/**}，停用 System 会把其它模块的写操作一并拒掉——
 * 那是「一个模块的启停影响所有人」，与实施文档 §4.3 的模块隔离原则相悖。
 *
 * <p><strong>位置说明</strong>：M01/M02/M03 把同类装配放在各自的 {@code infrastructure}
 * 包，本模块按本次交付的目录约束放在 {@code adapter/input/web}。
 * 逻辑与 M03 的 {@code IamWebConfiguration} 重复，待上提到 Core。
 */
@Configuration(value = "systemWebConfiguration", proxyBeanMethods = false)
public class SystemWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造装配。
     *
     * @param moduleRegistry 模块注册中心
     */
    public SystemWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SystemModuleGuardInterceptor(moduleRegistry))
                .addPathPatterns("/api/v1/system/**");
    }
}
