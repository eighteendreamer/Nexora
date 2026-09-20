package com.nexora.project;

import com.nexora.project.domain.repository.ProjectRepository;
import com.nexora.project.domain.service.ProjectCodePolicy;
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
 * <p><strong>只装配「依赖仓储」的领域服务</strong>：{@code ProjectMembershipPolicy} /
 * {@code ProjectLifecyclePolicy} / {@code ProjectVisibilityResolver} 本身不依赖容器，
 * 由应用层直接 {@code new}，在这里登记它们只会多一层间接。
 * 唯一需要容器的是 {@link ProjectCodePolicy}——它依赖 {@link ProjectRepository} 做编码查重。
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
}
