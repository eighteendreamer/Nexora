package com.nexora.ai.domain.repository;

import com.nexora.ai.domain.model.AiAnalysis;
import java.util.List;
import java.util.Optional;

/** 分析结论仓储（{@code platform.ai_analysis}）。 */
public interface AiAnalysisStore {

    /**
     * 插入。
     *
     * @param analysis 聚合
     * @return 带标识的聚合
     */
    AiAnalysis insert(AiAnalysis analysis);

    /**
     * 按标识查（租户内）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 分析
     */
    Optional<AiAnalysis> findById(long tenantId, long id);

    /**
     * 分页（租户内，按时间倒序）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表
     */
    List<AiAnalysis> findPage(long tenantId, int offset, int limit);

    /**
     * 计数。
     *
     * @param tenantId 租户
     * @return 总数
     */
    long count(long tenantId);
}
