package com.nexora.tenant;

import com.nexora.tenant.domain.repository.TenantMemberRepository;
import com.nexora.tenant.domain.repository.TenantRepository;
import com.nexora.tenant.domain.service.TenantCodeUniquenessPolicy;
import com.nexora.tenant.domain.service.TenantOwnershipPolicy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Nexora_Tenant 模块装配。
 *
 * <p>只装配领域服务——领域对象本身不交给 Spring 管理，保持领域层不依赖容器。
 * 仓储实现与 Mapper 由各自的 {@code @Repository} / {@code @Mapper} 注解自动装配。
 */
@Configuration(proxyBeanMethods = false)
public class ModuleConfiguration {

    /**
     * 租户编码唯一性策略。
     *
     * @param tenantRepository 租户仓储
     * @return 策略实例
     */
    @Bean
    public TenantCodeUniquenessPolicy tenantCodeUniquenessPolicy(
            TenantRepository tenantRepository) {
        return new TenantCodeUniquenessPolicy(tenantRepository);
    }

    /**
     * 租户所有者保底策略。
     *
     * @param tenantMemberRepository 成员仓储
     * @return 策略实例
     */
    @Bean
    public TenantOwnershipPolicy tenantOwnershipPolicy(
            TenantMemberRepository tenantMemberRepository) {
        return new TenantOwnershipPolicy(tenantMemberRepository);
    }
}
