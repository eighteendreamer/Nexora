package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.ProjectMilestone;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 里程碑仓储。
 *
 * <p>「按项目聚合」的标准 CRUD。{@link #findById} <strong>必须同时给出 {@code projectId}</strong>：
 * 顺带确认这个里程碑确实属于该项目与当前租户。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 */
public interface ProjectMilestoneRepository {

    /**
     * 查某项目的全部里程碑（按排序序号）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 里程碑列表
     */
    List<ProjectMilestone> findByProject(long tenantId, long projectId);

    /**
     * 按项目批量统计里程碑数（单次 {@code GROUP BY project_id}，消除项目列表加载全量实体与 N+1）。
     *
     * @param tenantId   租户标识
     * @param projectIds 项目标识集合，为空时返回空映射
     * @return 项目标识 → 里程碑数
     */
    Map<Long, Long> countByProjects(long tenantId, Collection<Long> projectIds);

    /**
     * 按标识查询（必须带项目标识）。
     *
     * @param tenantId    租户标识
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @return 里程碑，不存在或不属于该项目时为空
     */
    Optional<ProjectMilestone> findById(long tenantId, long projectId, long milestoneId);

    /**
     * 保存里程碑（不存在则插入，存在则更新）。
     *
     * @param milestone 里程碑
     * @return 保存后的里程碑
     */
    ProjectMilestone save(ProjectMilestone milestone);

    /**
     * 删除里程碑。
     *
     * @param tenantId    租户标识
     * @param projectId   项目标识
     * @param milestoneId 里程碑标识
     * @return 删除成功返回 {@code true}
     */
    boolean delete(long tenantId, long projectId, long milestoneId);
}
