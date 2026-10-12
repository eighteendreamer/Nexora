package com.nexora.log.domain.repository;

import com.nexora.log.domain.model.LogAlert;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 告警（当前状态）仓储 —— <strong>每规则一条</strong>（库层唯一索引
 * {@code uk_log_alert_rule} 保证）。
 */
public interface LogAlertRepository {

    /**
     * 插入（首次进入 {@code FIRING}）。
     *
     * @param alert 告警
     * @return 落库后的告警
     */
    LogAlert insert(LogAlert alert);

    /**
     * 乐观锁更新（评估轮推进状态）。
     *
     * @param alert 告警（{@code version} = 期望旧版本）
     * @return 落库后的告警（版本不匹配时为空）
     */
    Optional<LogAlert> updateWithVersion(LogAlert alert);

    /**
     * 按规则查（规则列表页联状态 —— 单条）。
     *
     * @param tenantId 租户标识
     * @param ruleId   规则标识
     * @return 告警
     */
    Optional<LogAlert> findByRuleId(long tenantId, long ruleId);

    /**
     * 批量查（规则列表页联状态 —— 一次查询，不是 N+1）。
     *
     * @param tenantId 租户标识
     * @param ruleIds  规则标识集合
     * @return 规则 id → 告警（**从未触发**的规则不在 map 里）
     */
    Map<Long, LogAlert> findByRuleIds(long tenantId, Collection<Long> ruleIds);
}
