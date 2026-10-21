package com.nexora.ai.domain.repository;

import com.nexora.ai.domain.model.AiInvocation;
import com.nexora.ai.domain.model.InvocationPurpose;
import com.nexora.ai.domain.model.InvocationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 调用记录仓储（{@code platform.ai_invocation} —— <b>append-only</b>）。
 *
 * <h2>⚠️ 只有 {@code insert}，没有 update / delete</h2>
 * <p>这是 {@code 02} §4.2 的形状保证：调用记录是**不可变事实**。
 * 接口上不给改的方法，比给了再在注释里说「别改」可靠（{@code MEMORY.md} 1.8④）。
 */
public interface AiInvocationStore {

    /**
     * 追加一条。
     *
     * @param invocation 记录
     * @return 带标识的记录
     */
    AiInvocation insert(AiInvocation invocation);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 记录
     */
    Optional<AiInvocation> findById(long tenantId, long id);

    /**
     * 分页（租户内，按时间倒序）。
     *
     * @param tenantId 租户
     * @param purpose  用途筛选（可空）
     * @param offset   偏移
     * @param limit    条数
     * @return 列表
     */
    List<AiInvocation> findPage(long tenantId, InvocationPurpose purpose, int offset, int limit);

    /**
     * 计数（租户内，用途筛选可空）。
     *
     * @param tenantId 租户
     * @param purpose  用途（可空）
     * @return 总数
     */
    long count(long tenantId, InvocationPurpose purpose);

    /**
     * ⚠️ 日上限计数：本租户自 {@code since} 起的调用数。
     *
     * <p>⚠️ 日上限用 {@code status = null}（**含失败** —— 失败也花了钱）；
     * 概览页的「今日失败数」传 {@code FAILED}。
     *
     * @param tenantId 租户
     * @param since    起始时刻（UTC 当日 0 点）
     * @param status   状态筛选（可空 = 全部）
     * @return 条数
     */
    long countSince(long tenantId, Instant since, InvocationStatus status);
}
