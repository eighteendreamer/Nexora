package com.nexora.project.domain.repository;

import com.nexora.project.domain.model.ProjectView;
import java.util.List;
import java.util.Optional;

/**
 * 项目视图仓储。
 *
 * <p>「按项目聚合」的标准 CRUD。{@link #findById} <strong>必须同时给出 {@code projectId}</strong>：
 * 顺带确认这个视图确实属于该项目与当前租户。
 *
 * <p><strong>可见性过滤在 SQL 里</strong>：{@link #findByProject} 接收 {@code viewerId}，
 * 返回「共享视图 + 查看者自己的私有视图」。若先查全量再在 Java 里过滤，
 * 调用方很容易漏写过滤而把别人的私有视图泄露出去——而这类错误不会报错。
 *
 * <p>所有方法显式带 {@code tenantId}，不提供「不带租户查全部」的重载。
 */
public interface ProjectViewRepository {

    /**
     * 查某项目对指定查看者可见的视图。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param viewerId  查看者账号标识（用于筛出他自己的私有视图）
     * @return 视图列表
     */
    List<ProjectView> findByProject(long tenantId, long projectId, String viewerId);

    /**
     * 按标识查询（必须带项目标识）。
     *
     * <p><strong>不做可见性过滤</strong>：私有视图的可见性判定需要「查看者是谁」，
     * 而调用方拿到记录后还要判「他是 {@code ownerId} 还是项目 {@code OWNER}」，
     * 因此过滤放在应用层会漏。调用方拿到 {@code null} 与「拿到但不可见」应当
     * <strong>返回同一个错误码</strong> {@code PROJECT_VIEW_NOT_FOUND}（不泄露存在性）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param viewId    视图标识
     * @return 视图，不存在或不属于该项目时为空
     */
    Optional<ProjectView> findById(long tenantId, long projectId, long viewId);

    /**
     * 统计某项目的视图数（用于视图上限判定）。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @return 视图数
     */
    long countByProject(long tenantId, long projectId);

    /**
     * 保存视图（不存在则插入，存在则更新）。
     *
     * @param view 视图
     * @return 保存后的视图
     */
    ProjectView save(ProjectView view);

    /**
     * 删除视图。
     *
     * @param tenantId  租户标识
     * @param projectId 项目标识
     * @param viewId    视图标识
     * @return 删除成功返回 {@code true}
     */
    boolean delete(long tenantId, long projectId, long viewId);
}
