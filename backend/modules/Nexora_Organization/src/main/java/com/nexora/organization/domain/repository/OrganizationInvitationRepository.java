package com.nexora.organization.domain.repository;

import com.nexora.organization.domain.model.InvitationStatus;
import com.nexora.organization.domain.model.OrganizationInvitation;
import java.util.List;
import java.util.Optional;

/**
 * 企业邀请仓储。
 *
 * <p>除 {@link #findByToken(String)} 外，所有查询强制携带 {@code tenantId} 与
 * {@code organizationId}。
 *
 * <p>{@code findByToken} 是刻意的跨企业查询：接受邀请时用户尚未归属任何企业，
 * 不应要求他先知道企业标识，由令牌本身确定企业（{@code 04-api-contract.md} §7.4）。
 * 令牌是全局唯一的高熵随机值，且返回的聚合自带 {@code tenantId} /
 * {@code organizationId}，后续写入仍受双层隔离约束。
 */
public interface OrganizationInvitationRepository {

    /**
     * 保存邀请（新增或更新）。
     *
     * @param invitation 邀请聚合
     * @return 保存后的邀请，已回填主键
     */
    OrganizationInvitation save(OrganizationInvitation invitation);

    /**
     * 按租户、企业与主键查询。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param invitationId   邀请标识
     * @return 邀请，不存在时为空
     */
    Optional<OrganizationInvitation> findById(
            long tenantId, long organizationId, long invitationId);

    /**
     * 按令牌查询邀请。用于接受邀请流程。
     *
     * @param token 邀请令牌
     * @return 邀请，不存在时为空
     */
    Optional<OrganizationInvitation> findByToken(String token);

    /**
     * 查询企业下的邀请。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param status         状态筛选，为 {@code null} 表示不筛选
     * @return 邀请列表，按创建时间倒序
     */
    List<OrganizationInvitation> findByOrganization(
            long tenantId, long organizationId, InvitationStatus status);

    /**
     * <strong>条件接受</strong>：只有邀请<u>仍然是 {@code PENDING}</u> 时才置为 {@code ACCEPTED}。
     *
     * <h2>⚠️⚠️ 为什么需要这个方法（2026-10-21 并发冒烟实测）</h2>
     * <p>「先读、再在内存里跃迁、最后 save」在并发下<strong>两个请求都会成功</strong>：
     * 它们读到的是同一个 {@code PENDING}，各自把内存对象改成 {@code ACCEPTED} 再整行写回，
     * 后写的覆盖先写的 —— 于是<strong>两个调用方都拿到 200</strong>，
     * 而「这张邀请已经被用过了」这条规则被悄悄绕过。
     *
     * <p>邀请表<strong>没有 {@code version} 列</strong>，所以不能用乐观锁，
     * 只能用<strong>条件更新</strong>（`MEMORY.md` 4.15）：把「状态仍然是 PENDING」
     * 写进 {@code WHERE}，<strong>影响 0 行 = 被别人先领走了</strong>。
     *
     * @param invitationId 邀请标识
     * @param acceptedAt   接受时间
     * @param operator     操作人
     * @return {@code true} = 本次抢到；{@code false} = 已被别人先接受（或已不是 PENDING）
     */
    boolean acceptIfPending(long invitationId, java.time.Instant acceptedAt, String operator);

    /**
     * 统计企业下的邀请总数。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 邀请总数
     */
    long countByOrganization(long tenantId, long organizationId);
}
