package com.nexora.iam;

import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.DataScopeResolver;
import com.nexora.iam.domain.service.DepartmentSubtreePort;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import com.nexora.iam.domain.service.LoginAttemptPolicy;
import com.nexora.iam.domain.service.PasswordPolicy;
import com.nexora.iam.domain.service.PermissionGrantPolicy;
import com.nexora.iam.domain.service.RoleInheritancePolicy;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_IAM 模块装配。
 *
 * <p>只装配领域服务——领域对象本身不交给 Spring 管理，保持领域层不依赖容器。
 * 仓储实现与 Mapper 由各自的 {@code @Repository} / {@code @Mapper} 注解自动装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，在同一应用上下文里会抛
 * {@code ConflictingBeanDefinitionException} 导致启动失败（M02 接入时已踩过）。
 *
 * <p>可调参数（登录失败阈值、锁定时长、密码最小长度）走配置项而非硬编码常量
 * （AGENTS.md：配置项默认应设计为可运行时调整）。
 */
@Configuration(value = "iamModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 密码强度策略。
     *
     * @param minLength 最小长度
     * @return 策略实例
     */
    @Bean
    public PasswordPolicy passwordPolicy(
            @Value("${nexora.iam.password.min-length:12}") int minLength) {
        return new PasswordPolicy(minLength);
    }

    /**
     * 登录失败锁定策略。
     *
     * @param maxAttempts 连续失败阈值
     * @param lockMinutes 锁定时长（分钟）
     * @return 策略实例
     */
    @Bean
    public LoginAttemptPolicy loginAttemptPolicy(
            @Value("${nexora.iam.login.max-attempts:5}") int maxAttempts,
            @Value("${nexora.iam.login.lock-minutes:15}") long lockMinutes) {
        return new LoginAttemptPolicy(maxAttempts, Duration.ofMinutes(lockMinutes));
    }

    /**
     * 角色继承策略。
     *
     * @param roleInheritanceRepository 继承关系仓储
     * @return 策略实例
     */
    @Bean
    public RoleInheritancePolicy roleInheritancePolicy(
            RoleInheritanceRepository roleInheritanceRepository) {
        return new RoleInheritancePolicy(roleInheritanceRepository);
    }

    /**
     * 权限授予策略。
     *
     * @param permissionRepository 权限点仓储
     * @return 策略实例
     */
    @Bean
    public PermissionGrantPolicy permissionGrantPolicy(PermissionRepository permissionRepository) {
        return new PermissionGrantPolicy(permissionRepository);
    }

    /**
     * 有效权限解析器（本模块核心读逻辑）。
     *
     * @param userRepository             用户仓储
     * @param userRoleRepository         用户-角色仓储
     * @param roleRepository             角色仓储
     * @param rolePermissionRepository   角色-权限仓储
     * @param roleInheritancePolicy      继承策略
     * @return 解析器实例
     */
    @Bean
    public EffectivePermissionResolver effectivePermissionResolver(
            UserRepository userRepository,
            UserRoleRepository userRoleRepository,
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            RoleInheritancePolicy roleInheritancePolicy) {
        return new EffectivePermissionResolver(
                userRepository,
                userRoleRepository,
                roleRepository,
                rolePermissionRepository,
                roleInheritancePolicy);
    }

    /**
     * 数据范围解析器。
     *
     * @param userRoleRepository     用户-角色仓储
     * @param departmentSubtreePort  部门子树端口（适配 M02）
     * @return 解析器实例
     */
    @Bean
    public DataScopeResolver dataScopeResolver(
            UserRoleRepository userRoleRepository, DepartmentSubtreePort departmentSubtreePort) {
        return new DataScopeResolver(userRoleRepository, departmentSubtreePort);
    }
}
