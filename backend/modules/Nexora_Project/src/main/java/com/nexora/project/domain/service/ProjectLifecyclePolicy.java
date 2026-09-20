package com.nexora.project.domain.service;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.project.domain.ProjectErrorCode;
import com.nexora.project.domain.model.Project;

/**
 * 项目生命周期判定。
 *
 * <p><strong>「归档后只读」的检查必须放在领域服务而不是控制器</strong>：
 * 控制器上的检查会被「未来新增的写接口」遗漏，而领域服务的检查是
 * <strong>所有写路径的必经之路</strong>。
 *
 * <p><strong>归档项目的写操作返回 409 而不是 403</strong>（决策 D83）：
 * 调用者确实有权限（权限点与项目角色都通过），只是<strong>对象状态不允许</strong>。
 * 返回 403 会让前端提示「权限不足」，把用户引去找管理员——而问题不在权限上。
 *
 * <p><strong>执行顺序</strong>（{@code 05-permission-matrix.md} §6.2）：
 * 权限点 → <strong>可见性</strong> → <strong>归档状态（本类）</strong> → 项目角色 → 乐观锁。
 * 归档状态必须排在项目角色<strong>之前</strong>：否则一个 {@code VIEWER} 在归档项目上
 * 会收到「角色不足」而不是「项目已归档」——同一个人在不同项目上收到不同的错误语义，
 * 前端无法统一处理。
 */
public class ProjectLifecyclePolicy {

    /**
     * 断言项目内容可写（未归档）。
     *
     * @param project 项目
     * @throws NexoraException 项目已归档
     */
    public void requireWritable(Project project) {
        if (project.isArchived()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ARCHIVED, "项目已归档，内容只读");
        }
    }

    /**
     * 断言项目可归档。
     *
     * @param project 项目
     * @throws NexoraException 项目已归档
     */
    public void requireArchivable(Project project) {
        if (project.isArchived()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_ARCHIVED, "项目已归档，不能重复归档");
        }
    }

    /**
     * 断言项目可恢复归档。
     *
     * @param project 项目
     * @throws NexoraException 项目未归档
     */
    public void requireUnarchivable(Project project) {
        if (!project.isArchived()) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_NOT_ARCHIVED, "项目未归档，无法恢复");
        }
    }

    /**
     * 断言版本匹配（乐观锁）。
     *
     * <p>这是<strong>前置检查</strong>，不是最终保证：真正的保证是
     * {@code UPDATE ... WHERE version = ?} 的影响行数。前置检查的价值是
     * 「在改动聚合之前就失败」，避免出现「改了内存对象、写库失败」的半完成状态。
     *
     * @param project         项目（携带加载时的版本）
     * @param expectedVersion 期望版本
     * @throws NexoraException 版本不匹配
     */
    public void requireVersionMatch(Project project, long expectedVersion) {
        if (project.version() != expectedVersion) {
            throw new NexoraException(
                    ProjectErrorCode.PROJECT_CONCURRENT_MODIFICATION,
                    "项目已被他人修改：期望版本 " + expectedVersion
                            + "，当前版本 " + project.version());
        }
    }

    /**
     * 项目是否可归档。
     *
     * @param project 项目
     * @return 未归档返回 {@code true}
     */
    public boolean canArchive(Project project) {
        return !project.isArchived();
    }

    /**
     * 项目是否可恢复归档。
     *
     * @param project 项目
     * @return 已归档返回 {@code true}
     */
    public boolean canUnarchive(Project project) {
        return project.isArchived();
    }
}
