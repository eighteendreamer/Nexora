package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.ProjectDocLink;
import java.util.List;
import java.util.Optional;

/**
 * 项目文档链接仓储。
 *
 * <p>「按项目聚合」的标准 CRUD。{@link #findById} <strong>必须同时给出 {@code projectId}</strong>：
 * 顺带确认这个链接确实属于该项目与当前租户。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 */
public interface ProjectDocLinkRepository {

    /**
     * 查某项目的全部文档链接（按排序序号）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 链接列表
     */
    List<ProjectDocLink> findByProject(long tenantId, long projectId);

    /**
     * 按标识查询（必须带项目标识）。
     *
     * @param tenantId   租户标识
     * @param projectId  项目标识
     * @param docLinkId  链接标识
     * @return 链接，不存在或不属于该项目时为空
     */
    Optional<ProjectDocLink> findById(long tenantId, long projectId, long docLinkId);

    /**
     * 统计某项目的文档链接数（用于链接上限判定）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 链接数
     */
    long countByProject(long tenantId, long projectId);

    /**
     * 保存链接（不存在则插入，存在则更新）。
     *
     * @param docLink 链接
     * @return 保存后的链接
     */
    ProjectDocLink save(ProjectDocLink docLink);

    /**
     * 删除链接。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param docLinkId 链接标识
     * @return 删除成功返回 {@code true}
     */
    boolean delete(long tenantId, long projectId, long docLinkId);
}
