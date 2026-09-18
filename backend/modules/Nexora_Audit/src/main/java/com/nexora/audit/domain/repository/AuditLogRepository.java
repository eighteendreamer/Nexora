package com.nexora.audit.domain.repository;

import com.nexora.audit.domain.model.AuditGroupCount;
import com.nexora.audit.domain.model.AuditLog;
import com.nexora.audit.domain.model.AuditLogQuery;
import com.nexora.core.common.pagination.PageSlice;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 审计记录仓储。
 *
 * <p><strong>刻意只有 {@link #append} 一个写方法</strong>：不可变性靠「没有方法」保证，
 * 而不是靠「约定不要调用」。任何新增的写方法都必须先经过评审
 * （{@code 01-module-design.md} §4.3）。
 *
 * <p><strong>为什么连「归档用的 delete」也不给仓储</strong>：归档是<strong>分区 DDL</strong>
 * （{@code DETACH PARTITION} / {@code DROP TABLE}），不是行级 {@code DELETE}。
 * 行级删除在分区表上会扫描全部分区且留下死元组，并且给出一条「能删审计」的代码路径
 * ——这条路径一旦存在，迟早会被某个「清理任务」调用。
 *
 * <p><strong>所有方法必须显式带 {@code tenantId}</strong>（查询条件内已含），
 * 不提供「不带 tenantId 查全部」的重载：否则调用方很容易写出「忘了带租户」的查询，
 * 表现为跨租户读到别人的审计记录，而这类越权<strong>不会报错</strong>，只会静默串数据。
 */
public interface AuditLogRepository {

    /**
     * 追加一条审计记录。这是<strong>唯一</strong>的写方法。
     *
     * @param log 审计记录
     */
    void append(AuditLog log);

    /**
     * 按标识查询。
     *
     * <p><strong>必须同时给出 {@code occurredAt}</strong>：分区表的主键是
     * {@code (id, occurred_at)}，只给 {@code id} 会扫描所有分区才能定位。
     * 顺带确认这条记录确实属于该租户，避免拿着别的租户的 {@code id} 来查。
     *
     * @param tenantId   租户标识
     * @param id         记录标识
     * @param occurredAt 事件发生时间（分区键）
     * @return 审计记录，不存在或不属于该租户时为空
     */
    Optional<AuditLog> findById(long tenantId, long id, Instant occurredAt);

    /**
     * 按条件分页查询。
     *
     * @param query 查询条件（内含租户与时间范围，不可缺省）
     * @return 分页结果
     */
    PageSlice<AuditLog> query(AuditLogQuery query);

    /**
     * 按条件计数。
     *
     * @param query 查询条件
     * @return 总条数
     */
    long count(AuditLogQuery query);

    /**
     * 统计高危记录数（供高危视角页与告警）。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @return 高危条数
     */
    long countHighRisk(long tenantId, Instant from, Instant to);

    /**
     * 按结果分组计数。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @return 每个结果的计数
     */
    List<AuditGroupCount> countByResult(long tenantId, Instant from, Instant to);

    /**
     * 按动作分组计数（取前 N）。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @param limit    返回条数上限
     * @return 动作计数，按计数倒序
     */
    List<AuditGroupCount> topActions(long tenantId, Instant from, Instant to, int limit);

    /**
     * 按操作人分组计数（取前 N）。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @param limit    返回条数上限
     * @return 操作人计数，按计数倒序
     */
    List<AuditGroupCount> topOperators(long tenantId, Instant from, Instant to, int limit);

    // 刻意没有 update / delete / deleteById / deleteAll
}
