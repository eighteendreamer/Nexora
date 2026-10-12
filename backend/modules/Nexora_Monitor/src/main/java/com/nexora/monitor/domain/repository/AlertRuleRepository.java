package com.nexora.monitor.domain.repository;

import com.nexora.monitor.domain.model.AlertRule;
import java.util.List;
import java.util.Optional;

/**
 * 告警规则仓储（{@code 01-module-design.md} §一）。
 */
public interface AlertRuleRepository {

    /**
     * 按标识查（<strong>带租户</strong>）。
     *
     * @param tenantId 租户标识
     * @param id       规则标识
     * @return 规则；不存在或不属于本租户时为空
     */
    Optional<AlertRule> findById(long tenantId, long id);

    /**
     * 分页列出本租户的规则。
     *
     * @param tenantId 租户标识
     * @param offset   偏移
     * @param limit    条数
     * @return 规则
     */
    List<AlertRule> findPage(long tenantId, int offset, int limit);

    /**
     * 本租户的规则总数。
     *
     * @param tenantId 租户标识
     * @return 总数
     */
    long countByTenant(long tenantId);

    /**
     * ⚠️ <strong>跨租户</strong>取一批已启用的规则（游标分页，求值任务用）。
     *
     * @param cursor 上一批的最大标识（首次传 {@code 0}）
     * @param limit  本批条数
     * @return 已启用的规则
     */
    List<AlertRule> findEnabledBatch(long cursor, int limit);

    /**
     * 规则名是否已被占用（唯一约束的预检）。
     *
     * @param tenantId  租户标识
     * @param name      规则名
     * @param excludeId 更新时要排除的自身标识，新建时传 {@code null}
     * @return 已存在返回 {@code true}
     */
    boolean existsName(long tenantId, String name, Long excludeId);

    /**
     * 批量按标识查（<strong>避免 N+1</strong>）。
     *
     * <p>⚠️ 告警列表要显示规则的<strong>名字与级别</strong>（级别在<strong>规则</strong>表上）——
     * 逐条查会让「一页 20 条告警」变成 21 次查询。
     *
     * @param tenantId 租户标识
     * @param ids      规则标识集合（<strong>空集合返回空 Map</strong>，不发 {@code IN ()}）
     * @return 规则标识 → 规则
     */
    java.util.Map<Long, AlertRule> findByIds(long tenantId, java.util.Collection<Long> ids);

    /**
     * 插入并回填标识。
     *
     * @param rule 规则
     * @return 带标识的规则
     */
    AlertRule insert(AlertRule rule);

    /**
     * 按乐观锁更新。
     *
     * @param rule 规则
     * @return 更新后的规则；版本冲突时为空
     */
    Optional<AlertRule> updateWithVersion(AlertRule rule);
}
