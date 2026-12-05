package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.ProjectCycle;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 迭代仓储。
 *
 * <p>「按项目聚合」的标准 CRUD。{@link #findById} <strong>必须同时给出 {@code projectId}</strong>
 * （与 M04 的「字典项操作必须带 {@code typeId}」同一思路）：顺带确认这个要素确实属于该项目
 * 与当前租户，避免拿着别的租户 / 别的项目的 id 来改。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 */
public interface ProjectCycleRepository {

    /**
     * 查某项目的全部迭代（按开始日期倒序）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 迭代列表
     */
    List<ProjectCycle> findByProject(long tenantId, long projectId);

    /**
     * 按项目批量统计迭代数（单次 {@code GROUP BY project_id}，消除项目列表加载全量实体与 N+1）。
     *
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合，为空时返回空映射
     * @return 项目标识 → 迭代数
     */
    Map<Long, Long> countByProjects(long tenantId, Collection<Long> projectIds);

    /**
     * 查某项目的当前 {@code ACTIVE} 迭代。
     *
     * <p>库层的部分唯一索引保证至多一条，因此返回 {@code Optional}。
     * <strong>它不能替代并发保护</strong>：激活迭代时仍要靠索引拒绝第二个
     * {@code ACTIVE}（「先查后写」在并发下会漏）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 当前迭代，不存在时为空
     */
    Optional<ProjectCycle> findActive(long tenantId, long projectId);

    /**
     * 按标识查询（必须带项目标识）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @return 迭代，不存在或不属于该项目时为空
     */
    Optional<ProjectCycle> findById(long tenantId, long projectId, long cycleId);

    /**
     * 保存迭代（不存在则插入，存在则更新）。
     *
     * @param cycle 迭代
     * @return 保存后的迭代
     */
    ProjectCycle save(ProjectCycle cycle);

    /**
     * 删除迭代。
     *
     * <p>只删迭代本身：M08 引用了该迭代的任务怎么办——M06 <strong>不检查</strong>
     * （依赖方向禁止）。M08 应订阅 {@code ProjectCycleStatusChangedEvent} 并自行告警。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param cycleId   迭代标识
     * @return 删除成功返回 {@code true}
     */
    boolean delete(long tenantId, long projectId, long cycleId);
}
