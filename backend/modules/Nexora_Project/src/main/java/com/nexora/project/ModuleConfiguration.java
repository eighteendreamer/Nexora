package com.nexora.project;

import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Project 模块装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02、M03、M04、M05 接入时都踩过）。
 * 因此这里显式写成 {@code projectModuleConfiguration}，不依赖默认命名。
 *
 * <p><strong>本阶段刻意不装配任何 bean</strong>：领域服务（{@code ProjectMembershipPolicy} /
 * {@code ProjectLifecyclePolicy} / {@code ProjectVisibilityResolver} 等）本身不依赖容器，
 * 由应用层直接 {@code new}；需要仓储参与的服务（如 {@code ProjectCodePolicy}）要等持久化层
 * 落地、仓储 bean 存在之后再在 {@code ModuleConfiguration} 里登记。
 * 在那之前声明 {@code @Bean} 会让应用上下文因为缺少 {@code ProjectRepository} 而启动失败
 * ——「先写装配、后写实现」会让整个应用起不来，这是本项目已经出现过一次的故障模式。
 *
 * <p>{@code proxyBeanMethods = false}：本类不调用自身的 {@code @Bean} 方法，
 * 关掉 CGLIB 代理可以少一层间接。
 */
@Configuration(value = "projectModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {
}
