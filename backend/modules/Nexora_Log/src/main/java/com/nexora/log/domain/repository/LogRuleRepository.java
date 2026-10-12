package com.nexora.log.domain.repository;

import com.nexora.log.domain.model.LogRule;
import java.util.List;
import java.util.Optional;

/**
 * 日志规则仓储。
 */
public interface LogRuleRepository {

    /**
     * 插入（返回带标识的对象）。
     *
     * @param rule 规则
     * @return 落库后的规则
     * @throws com.nexora.core.common.exception.NexoraException 名称重复（409
     *     {@code LOG_RULE_NAME_DUPLICATE}；适配器翻译唯一约束冲突）
     */
    LogRule insert(LogRule rule);

    /**
     * 按标识查（带租户）。
     *
     * @param tenantId 租户标识
     * @param ruleId   规则标识
     * @return 规则
     */
    Optional<LogRule> findById(long tenantId, long ruleId);

    /**
     * 乐观锁更新。
     *
     * @param rule 规则（{@code version} = 期望旧版本）
     * @return 落库后的规则
     */
    Optional<LogRule> updateWithVersion(LogRule rule);

    /**
     * 列表（按 id 升序）。
     *
     * @param tenantId 租户标识
     * @param offset   偏移
     * @param limit    条数
     * @return 规则清单
     */
    List<LogRule> findPage(long tenantId, int offset, int limit);

    /**
     * 计数。
     *
     * @param tenantId 租户标识
     * @return 总数
     */
    long count(long tenantId);

    /**
     * <strong>定时任务用</strong>：全部启用的规则（跨租户）。
     *
     * @return 启用的规则
     */
    List<LogRule> findAllEnabled();
}
