package com.nexora.project.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Nexora_Project Web 层装配。
 *
 * <p>只注册一个拦截器：{@link ModuleGuardInterceptor}——本模块被停用后
 * <strong>拒绝写操作</strong>（返回 {@code MODULE_DISABLED}），<strong>读操作照常放行</strong>。
 * 读写不对称是刻意的（{@code 01-module-design.md} §4.6.3）：模块停用后
 * 「项目列表打不开」会让用户失去对既有数据的访问，而停用一个模块的本意是
 * 「不要再往里写」，不是「把已有数据藏起来」。
 *
 * <p><strong>路径限定 {@code /api/v1/projects/**}</strong>：守卫只对本模块的接口生效。
 * 若注册到 {@code /api/v1/**}，停用 Project 会把其它模块的写操作一并拒掉——
 * 那是「一个模块的启停影响所有人」，与实施文档 §4.3 的模块隔离原则相悖。
 *
 * <p><strong>为什么放在 {@code adapter/input/web}</strong>：它与控制器同属输入适配层，
 * 且路径前缀是接口契约的一部分（{@code 04-api-contract.md} 的 §1 约定
 * {@code /api/v1/projects}）。放在 {@code infrastructure} 会让「改接口路径」
 * 需要同时改两个包里的文件。守卫逻辑本身已上提为 Core 的
 * {@link ModuleGuardInterceptor}，本类只负责声明本模块的 URL 前缀与模块短名。
 *
 * <p><strong>这里不注册权限拦截器</strong>：权限点判定由 M03 的全局拦截器承担
 * （{@code 05-permission-matrix.md} §5.1），本模块只写 {@code @RequiresPermission} 注解。
 * 再注册一层会让「谁在判定权限」有两个答案。
 */
@Configuration(value = "projectWebConfiguration", proxyBeanMethods = false)
public class ProjectWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造装配。
     *
     * @param moduleRegistry 模块注册中心
     */
    public ProjectWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("project", moduleRegistry))
                .addPathPatterns("/api/v1/projects/**");
    }
}
