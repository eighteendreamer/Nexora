package com.nexora.cicd.domain.repository;

import com.nexora.cicd.domain.model.CiPipeline;
import com.nexora.cicd.domain.model.PipelineName;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 流水线仓储（{@code 02-domain-model.md} §3；{@code 03} 表二）。
 */
public interface CiPipelineRepository {

    /**
     * 插入并返回带主键的对象。
     *
     * @param pipeline 新流水线
     * @return 落库后的流水线
     */
    CiPipeline insert(CiPipeline pipeline);

    /**
     * 按主键查询（租户内、未软删）。
     *
     * @param tenantId 租户
     * @param id       标识
     * @return 流水线
     */
    Optional<CiPipeline> findById(long tenantId, long id);

    /**
     * 按名称查询（仓库内、未软删——重名预检查）。
     *
     * @param tenantId     租户
     * @param repositoryId 仓库
     * @param name         名称
     * @return 流水线
     */
    Optional<CiPipeline> findByName(long tenantId, long repositoryId, PipelineName name);

    /**
     * 分页（租户内、未软删、id 升序）。
     *
     * @param tenantId 租户
     * @param offset   偏移
     * @param limit    条数
     * @return 列表
     */
    List<CiPipeline> findPage(long tenantId, int offset, int limit);

    /**
     * 计数（租户内、未软删）。
     *
     * @param tenantId 租户
     * @return 总数
     */
    long count(long tenantId);

    /**
     * 全量列出（租户内、未软删）——runners 页的「被哪些 pipeline 引用」用
     * （pipeline 数量级小，Java 侧分组；不为此加分组查询）。
     *
     * @param tenantId 租户
     * @return 列表
     */
    List<CiPipeline> findAll(long tenantId);

    /**
     * 乐观锁更新（保存 = 版本递增在实现层；0 行 = 版本冲突或已删）。
     *
     * @param pipeline 聚合（须带 id 与期望版本）
     * @return 更新后的聚合（0 行 = 空）
     */
    Optional<CiPipeline> updateWithVersion(CiPipeline pipeline);

    /**
     * 软删（条件：版本匹配 + 未删）。
     *
     * @param tenantId        租户
     * @param id              标识
     * @param expectedVersion 期望版本
     * @param at              删除时间
     * @param operator        操作者
     * @return 是否命中
     */
    boolean softDelete(long tenantId, long id, long expectedVersion, Instant at, String operator);

    /**
     * 仓库下的**启用**流水线（未软删——webhook 匹配的候选集）。
     *
     * @param tenantId     租户
     * @param repositoryId 仓库
     * @return 列表
     */
    List<CiPipeline> findEnabledByRepository(long tenantId, long repositoryId);

    /**
     * 定时扫描的候选集：**所有租户**里启用且配置了 schedule 的流水线（未软删）。
     *
     * <p>⚠️ **不带租户过滤是刻意的**：调度器是平台级组件（跨租户扫描——
     * {@code 01} D108）；判定「到期」在扫描任务里做（cron 求值），本方法只取候选。
     *
     * @return 候选列表
     */
    List<CiPipeline> findAllSchedulable();
}
