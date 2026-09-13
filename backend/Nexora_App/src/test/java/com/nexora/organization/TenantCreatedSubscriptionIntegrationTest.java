package com.nexora.organization;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.organization.domain.model.Organization;
import com.nexora.organization.domain.model.OrganizationCode;
import com.nexora.organization.domain.repository.OrganizationRepository;
import com.nexora.tenant.application.TenantCommandService;
import com.nexora.tenant.application.command.CreateTenantCommand;
import com.nexora.tenant.domain.model.Tenant;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 租户创建 → 自动建企业 的订阅链路集成测试。
 *
 * <p>对应 {@code 01-module-design.md} §8.1 与设计决策 D33。这是跨模块事件订阅
 * （M01 发布 {@code TenantCreatedEvent} → M02 {@code TenantCreatedEventListener}）
 * 的端到端验证，覆盖的正是「M01 未导出事件时无法接线」这一缺口修复后的行为。
 *
 * <p>刻意<strong>不加</strong> {@code @Transactional}：事件在发布方事务
 * <strong>提交后</strong>才投递给订阅方，若测试自身包在事务里，提交不会发生，
 * 订阅永远不触发。因此本类让租户创建真实提交（数据以随机编码区分，不清理）。
 *
 * <p>订阅方可能异步执行，故用轮询等待而非立即断言。
 */
class TenantCreatedSubscriptionIntegrationTest extends AbstractIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final long POLL_MILLIS = 50L;

    @Autowired
    private TenantCommandService tenantCommandService;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Test
    @DisplayName("创建租户后应自动创建同名企业")
    void 创建租户后自动建企业() {
        String code = "t-" + UUID.randomUUID().toString().substring(0, 8);
        Tenant tenant = tenantCommandService.createTenant(
                new CreateTenantCommand(code, "订阅测试租户", "u-sub-1", null), "sub-test");

        Organization created = awaitOrganization(tenant.getId(), code)
                .orElseThrow(() -> new AssertionError("租户创建后未自动生成企业，编码=" + code));

        assertThat(created.getTenantId()).isEqualTo(tenant.getId());
        assertThat(created.getCode().value()).isEqualTo(code);
        assertThat(created.getName().value()).isEqualTo("订阅测试租户");
    }

    private Optional<Organization> awaitOrganization(long tenantId, String code) {
        OrganizationCode organizationCode = OrganizationCode.of(code);
        Instant deadline = Instant.now().plus(WAIT);
        Optional<Organization> found =
                organizationRepository.findByCode(tenantId, organizationCode);
        while (found.isEmpty() && Instant.now().isBefore(deadline)) {
            try {
                Thread.sleep(POLL_MILLIS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
            found = organizationRepository.findByCode(tenantId, organizationCode);
        }
        return found;
    }
}
