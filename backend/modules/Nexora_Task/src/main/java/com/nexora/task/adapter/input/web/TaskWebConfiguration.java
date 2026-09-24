package com.nexora.task.adapter.input.web;

import com.nexora.core.module.ModuleGuardInterceptor;
import com.nexora.core.module.ModuleRegistry;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Nexora_Task Web 层装配。
 *
 * <p>只注册一个拦截器：{@link ModuleGuardInterceptor}——本模块被停用后
 * <strong>拒绝写操作</strong>（返回 {@code MODULE_DISABLED}），<strong>读操作照常放行</strong>。
 * 读写不对称是刻意的（{@code 01-module-design.md}）：模块停用后
 * 「任务列表打不开」会让用户失去对既有数据的访问，而停用一个模块的本意是
 * 「不要再往里写」，不是「把已有数据藏起来」。
 *
 * <p><strong>为什么是三个路径模式</strong>（契约 §1.4）：本模块的接口分布在
 * 三个 URL 前缀下，只注册其中一部分会让守卫出现<strong>可绕过的缺口</strong>。
 *
 * <table border="1">
 *   <caption>路径前缀与理由</caption>
 *   <tr><th>路径</th><th>承载的接口</th><th>为什么不能省</th></tr>
 *   <tr><td>{@code /api/v1/tasks/&#42;&#42;}</td>
 *       <td>任务主体、流转、评论、附件、关联、工时、变更记录、自定义字段</td>
 *       <td>本模块的主前缀</td></tr>
 *   <tr><td>{@code /api/v1/projects/&#42;/tasks/&#42;&#42;}</td>
 *       <td>项目内任务列表、子任务树、看板</td>
 *       <td>这条路径挂在 M06 的 URL 空间下。它同时也会命中 M06 注册的
 *           {@code /api/v1/projects/&#42;&#42;} 守卫（模块名 {@code project}）——
 *           两个拦截器都跑是<strong>正确</strong>的：任务模块停用要拦它，
 *           项目模块停用也要拦它（项目都停用了，项目内的任务列表没有意义）</td></tr>
 *   <tr><td>{@code /api/v1/projects/&#42;/issues}</td>
 *       <td>缺陷列表（= 任务列表 + {@code taskType} 过滤的语义别名）</td>
 *       <td><strong>最易漏的一条</strong>：它的前缀是 {@code /projects}，
 *           看起来属于 M06，但内容是 M08 的。漏注册的后果是
 *           「M08 被禁用后缺陷列表仍然可读」，而这是<strong>静默的</strong>
 *           ——不会报错，只会在审计时被发现（契约 §1.4 的显式提醒）</td></tr>
 * </table>
 *
 * <p><strong>为什么放在 {@code adapter/input/web}</strong>：它与控制器同属输入适配层，
 * 且路径前缀是接口契约的一部分（{@code 04-api-contract.md} §1）。放在
 * {@code infrastructure} 会让「改接口路径」需要同时改两个包里的文件。
 * 守卫逻辑本身已上提为 Core 的 {@link ModuleGuardInterceptor}，
 * 本类只负责声明本模块的 URL 前缀与模块短名。
 *
 * <p><strong>这里不注册权限拦截器</strong>：权限点判定由 M03 的全局拦截器承担
 * （{@code 05-permission-matrix.md} §5.1），本模块只写 {@code @RequiresPermission} 注解。
 * 再注册一层会让「谁在判定权限」有两个答案。
 */
@Configuration(value = "taskWebConfiguration", proxyBeanMethods = false)
public class TaskWebConfiguration implements WebMvcConfigurer {

    private final ModuleRegistry moduleRegistry;

    /**
     * 构造装配。
     *
     * @param moduleRegistry 模块注册中心
     */
    public TaskWebConfiguration(ModuleRegistry moduleRegistry) {
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ModuleGuardInterceptor("task", moduleRegistry))
                .addPathPatterns(
                        "/api/v1/tasks/**",
                        "/api/v1/projects/*/tasks/**",
                        "/api/v1/projects/*/issues");
    }
}
