package com.nexora.monitor.domain.repository;

import com.nexora.monitor.domain.model.Alert;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertState;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 告警仓储（{@code 01-module-design.md} §一）。
 *
 * <h2>⚠️ 一条规则对一个对象<u>只有一条</u>告警</h2>
 * <p>本表存的是「<strong>当前状态</strong>」，不是历史
 * （库层 {@code uk_alert_rule_subject}；{@code 03-database-design} §4.6）。
 * ⚠️ 代价如实登记：「过去 24h 响过几次」<strong>查不出来</strong>。
 */
public interface AlertRepository {

    /**
     * 按标识查（<strong>带租户</strong>）。
     *
     * <p>⚠️ 它<strong>必须</strong>存在：确认 / 静默是<strong>按 id 操作</strong>的端点，
     * 而 {@link #findByRuleAndSubject} 要求先知道「规则 + 对象」——
     * 让端点用「把整页查出来再筛」是<strong>既慢又容易漏</strong>
     * （分页一页装不下时就查不到）。
     *
     * @param tenantId 租户标识
     * @param id       告警标识
     * @return 告警；不存在<strong>或不属于本租户</strong>时为空
     */
    Optional<Alert> findById(long tenantId, long id);

    /**
     * 按「规则 + 对象」查（<strong>带租户</strong>）。
     *
     * <p>它是求值链路的<strong>唯一入口</strong> —— 求值前先取当前状态，
     * 而不是从「历史」推断（{@code 02} §5.5）。
     *
     * @param tenantId   租户标识
     * @param ruleId     规则标识
     * @param subjectKey 告警对象键（{@code "server:12"} / {@code "probe:34"}）
     * @return 告警；不存在时为空
     */
    Optional<Alert> findByRuleAndSubject(long tenantId, long ruleId, String subjectKey);

    /**
     * 分页查本租户的告警。
     *
     * <p>⚠️ {@code severity} 在<strong>规则</strong>表上 —— 实现里要 join
     * {@code alert_rule}（这是本仓储<strong>唯一</strong>的跨表查询，别的地方都不许）。
     *
     * @param tenantId 租户标识
     * @param state    状态过滤，可为 {@code null}
     * @param severity 级别过滤，可为 {@code null}
     * @param offset   偏移
     * @param limit    条数
     * @return 告警
     */
    List<Alert> findPage(
            long tenantId, AlertState state, AlertSeverity severity, int offset, int limit);

    /**
     * 计数（与 {@link #findPage} 用<strong>同一组过滤条件</strong>）。
     *
     * @param tenantId 租户标识
     * @param state    状态过滤，可为 {@code null}
     * @param severity 级别过滤，可为 {@code null}
     * @return 总数
     */
    long countByTenant(long tenantId, AlertState state, AlertSeverity severity);

    /**
     * 按状态分组计数（总览页用）。
     *
     * <p>⚠️ 返回的 Map <strong>只包含有数据的状态</strong> ——
     * 调用方要自己补零（{@code 04} §3.2 的 {@code alertCounts} 是四个键，
     * 而库里可能一个 {@code PENDING} 都没有）。
     *
     * @param tenantId 租户标识
     * @return 状态 → 条数
     */
    Map<AlertState, Long> countByState(long tenantId);

    /**
     * 插入并回填标识。
     *
     * @param alert 告警
     * @return 带标识的告警
     */
    Alert insert(Alert alert);

    /**
     * 按乐观锁更新。
     *
     * @param alert 告警
     * @return 更新后的告警；版本冲突时为空
     */
    Optional<Alert> updateWithVersion(Alert alert);
}
