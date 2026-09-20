package com.nexora.project;

import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectCodePolicy;
import com.nexora.project.domain.service.ProjectCustomFieldValidator;
import com.nexora.project.domain.service.ProjectLifecyclePolicy;
import com.nexora.project.domain.service.ProjectMembershipPolicy;
import com.nexora.project.domain.service.ProjectVisibilityResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Project 模块装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02、M03、M04、M05 接入时都踩过）。
 * 因此这里显式写成 {@code projectModuleConfiguration}，不依赖默认命名。
 *
 * <p><strong>这里装配全部领域服务</strong>：{@code ProjectCodePolicy} 依赖仓储，
 * 其余四个（{@code ProjectLifecyclePolicy} / {@code ProjectMembershipPolicy} /
 * {@code ProjectVisibilityResolver} / {@code ProjectCustomFieldValidator}）
 * 本身无状态。它们仍然登记为 bean，而不是让应用层各自 {@code new}：
 * 这四个类承载的都是「同一条规则只能有一处实现」的判定
 * （归档状态、项目角色、可见性过滤、自定义字段校验），
 * 各自 {@code new} 会让「线上跑的是哪一份」无法回答——而它们出错的后果
 * （漏过滤、漏校验）都不会报错。
 *
 * <p>这一条 {@code @Bean} 是<strong>在持久化层落地之后</strong>才加上去的：
 * 先声明装配、后写实现会让应用上下文因为找不到 {@code ProjectRepository} 而启动失败，
 * 那是本项目已经出现过一次的故障模式（{@code ProjectRepositoryImpl} 与 7 个 Mapper
 * 在同一次改动里落地，因此现在依赖是齐的）。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法，
 * 关掉 CGLIB 代理可以少一层间接。
 */
@Configuration(value = "projectModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 项目编码策略。
     *
     * <p>它把「归一 → 校验 → 查重」收在一处，是编码查重的唯一入口；
     * 装配成 bean 是为了让应用层与订阅方拿到的是同一个实例，
     * 而不是各自 {@code new} 一份（各自 new 本身无害，但会让「策略有没有被替换」
     * 变得难以回答）。
     *
     * @param projectRepository 项目仓储
     * @return 编码策略
     */
    @Bean
    public ProjectCodePolicy projectCodePolicy(ProjectRepository projectRepository) {
        return new ProjectCodePolicy(projectRepository);
    }

    /**
     * 项目生命周期策略（归档状态与乐观锁前置检查）。
     *
     * <p>它本身无状态，但<strong>必须登记为 bean</strong>：
     * {@code ProjectAccessGuard} 通过构造注入拿它，而「可见性 → 状态 → 角色」的
     * 执行顺序只有一处实现。让每个调用点各自 {@code new} 会让「策略被替换」
     * 这件事无法回答——排查时无法确定线上跑的是哪一份。
     *
     * @return 生命周期策略
     */
    @Bean
    public ProjectLifecyclePolicy projectLifecyclePolicy() {
        return new ProjectLifecyclePolicy();
    }

    /**
     * 项目角色策略（「能不能以某角色操作」的唯一实现，含治理者规则）。
     *
     * @return 角色策略
     */
    @Bean
    public ProjectMembershipPolicy projectMembershipPolicy() {
        return new ProjectMembershipPolicy();
    }

    /**
     * 可见性解析器（数据范围快照 → 查询条件的<strong>唯一</strong>实现）。
     *
     * <p>这一条尤其不能省：可见性是本模块最容易漏写的一步，而漏写<strong>不会报错</strong>
     * ——只会表现为「某个入口能读到不该读的项目」。收成一个 bean 之后，
     * 「有没有第二份过滤实现」是一个可以用 grep 回答的问题。
     *
     * @return 可见性解析器
     */
    @Bean
    public ProjectVisibilityResolver projectVisibilityResolver() {
        return new ProjectVisibilityResolver();
    }

    /**
     * 项目级自定义字段校验器。
     *
     * <p>它的校验规则（定义存在、启用、必填、类型、引用完整性、敏感值形态）
     * 来自 {@code 02-domain-model.md} §9.4，是写入口与创建入口共用的同一份判定。
     *
     * @return 自定义字段校验器
     */
    @Bean
    public ProjectCustomFieldValidator projectCustomFieldValidator() {
        return new ProjectCustomFieldValidator();
    }
}
