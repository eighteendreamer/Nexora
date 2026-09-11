package com.nexora.tenant.domain.repository;

import com.nexora.tenant.domain.model.TenantMember;
import java.util.List;
import java.util.Optional;

/**
 * 租户成员仓储。
 *
 * <p>所有查询都必须携带 {@code tenantId}，禁止提供不带租户维度的查询方法——
 * 这是租户数据隔离在仓储层的强制手段（{@code 05-permission-matrix.md} §5）。
 */
public interface TenantMemberRepository {

    /**
     * 保存成员。
     *
     * @param member 成员聚合
     * @return 保存后的成员，已回填主键
     */
    TenantMember save(TenantMember member);

    /**
     * 按租户与用户查询成员（含已移除记录）。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 成员，不存在时为空
     */
    Optional<TenantMember> findByTenantAndUser(long tenantId, String userId);

    /**
     * 查询租户内生效中的成员。
     *
     * @param tenantId 租户标识
     * @return 成员列表
     */
    List<TenantMember> findActiveByTenant(long tenantId);

    /**
     * 统计租户内生效中的所有者数量。
     *
     * <p>用于「租户必须保留至少一个所有者」的校验。
     *
     * @param tenantId 租户标识
     * @return 所有者数量
     */
    long countActiveOwners(long tenantId);

    /**
     * 查询用户生效中成员关系所属的租户标识列表。
     *
     * <p>用于登录后的租户切换器，此查询是跨租户的，但不返回任何租户内部数据。
     *
     * @param userId 用户标识
     * @return 租户标识列表
     */
    List<Long> findActiveTenantIdsByUser(String userId);
}
