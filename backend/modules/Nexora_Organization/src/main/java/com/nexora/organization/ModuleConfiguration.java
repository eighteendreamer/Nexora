package com.nexora.organization;

import com.nexora.organization.domain.repository.DepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeDepartmentRepository;
import com.nexora.organization.domain.repository.EmployeeRepository;
import com.nexora.organization.domain.service.DepartmentCyclePolicy;
import com.nexora.organization.domain.service.DepartmentTreeService;
import com.nexora.organization.domain.service.EmployeeNoUniquenessPolicy;
import com.nexora.organization.domain.service.EmployeeStatusGuard;
import com.nexora.organization.domain.service.PrimaryDepartmentPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Organization 模块装配。
 *
 * <p>只装配领域服务——领域对象本身不交给 Spring 管理，保持领域层不依赖容器。
 * 仓储实现与 Mapper 由各自的 {@code @Repository} / {@code @Mapper} 注解自动装配。
 *
 * <p><strong>显式指定 bean 名</strong>：每个模块都有一个 {@code ModuleConfiguration}
 * 类放在模块根包，默认 bean 名都是 {@code moduleConfiguration}，
 * 在同一个应用上下文里会直接抛 {@code ConflictingBeanDefinitionException}
 * 导致启动失败。显式命名比改类名更稳——类名是各模块自己的约定，
 * 而 bean 名必须全局唯一。
 */
@Configuration(value = "organizationModuleConfiguration", proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 部门成环防护策略。
     *
     * @param departmentRepository 部门仓储
     * @return 策略实例
     */
    @Bean
    public DepartmentCyclePolicy departmentCyclePolicy(DepartmentRepository departmentRepository) {
        return new DepartmentCyclePolicy(departmentRepository);
    }

    /**
     * 部门树领域服务。
     *
     * @param departmentRepository 部门仓储
     * @param cyclePolicy          成环策略
     * @return 领域服务实例
     */
    @Bean
    public DepartmentTreeService departmentTreeService(
            DepartmentRepository departmentRepository, DepartmentCyclePolicy cyclePolicy) {
        return new DepartmentTreeService(departmentRepository, cyclePolicy);
    }

    /**
     * 工号唯一性策略。
     *
     * @param employeeRepository 员工仓储
     * @return 策略实例
     */
    @Bean
    public EmployeeNoUniquenessPolicy employeeNoUniquenessPolicy(
            EmployeeRepository employeeRepository) {
        return new EmployeeNoUniquenessPolicy(employeeRepository);
    }

    /**
     * 主部门唯一性策略。
     *
     * @param employeeDepartmentRepository 员工部门关系仓储
     * @return 策略实例
     */
    @Bean
    public PrimaryDepartmentPolicy primaryDepartmentPolicy(
            EmployeeDepartmentRepository employeeDepartmentRepository) {
        return new PrimaryDepartmentPolicy(employeeDepartmentRepository);
    }

    /**
     * 员工状态守卫。
     *
     * @return 守卫实例
     */
    @Bean
    public EmployeeStatusGuard employeeStatusGuard() {
        return new EmployeeStatusGuard();
    }
}
