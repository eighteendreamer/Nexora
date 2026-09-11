package com.nexora.tenant.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.tenant.domain.TenantErrorCode;
import com.nexora.tenant.domain.repository.TenantMemberRepository;
import java.util.Objects;

/**
 * 租户所有者保底策略。
 *
 * <p>不变式：任何时刻租户必须保留至少一个生效中的所有者。
 *
 * <p>为什么是领域服务而不是聚合内方法：该不变式需要统计同一租户下的多条
 * 成员记录，超出单个 {@code TenantMember} 聚合的一致性边界。
 */
public class TenantOwnershipPolicy {

    private final TenantMemberRepository memberRepository;

    public TenantOwnershipPolicy(TenantMemberRepository memberRepository) {
        this.memberRepository = Objects.requireNonNull(memberRepository, "成员仓储不能为空");
    }

    /**
     * 断言操作后租户仍保留至少一个生效中的所有者。
     *
     * @param tenantId             租户标识
     * @param targetIsCurrentOwner 目标成员当前是否为所有者
     * @param targetRemainsOwner   操作后目标成员是否仍为所有者
     * @throws NexoraException 会导致租户失去全部所有者
     */
    public void assertOwnerRetained(
            long tenantId, boolean targetIsCurrentOwner, boolean targetRemainsOwner) {
        if (!targetIsCurrentOwner || targetRemainsOwner) {
            // 不影响所有者数量，无需校验
            return;
        }
        long activeOwners = memberRepository.countActiveOwners(tenantId);
        if (activeOwners <= 1L) {
            throw new NexoraException(
                    TenantErrorCode.TENANT_LAST_OWNER,
                    "租户 " + tenantId + " 仅剩一个所有者，不可移除或降级；请先指定新的所有者");
        }
    }
}
