package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 任务 ↔ 需求关联持久化实体，对应 {@code project.task_requirement_link}
 * （{@code V802__task_link_and_worklog.sql}）。
 *
 * <p>多对多，<strong>不独立成聚合</strong>：领域侧的仓储只返回 / 接收
 * {@code List<Long>}（需求 id），本实体只服务于查询与增删。
 *
 * <p><strong>用 {@code created_at} / {@code created_by} 而不是 {@code updated_*}</strong>：
 * 关联是「挂上 / 摘掉」，没有「修改」这个动作（整体替换 = 删旧 + 插新），
 * 因此保留首次挂上的时间与人是历史事实。
 *
 * <p><strong>不建到 {@code project.requirement} 的外键</strong>（跨模块不建外键）：
 * 需求被 M07 物理删除时本表不会自动清理——但 M07 不提供物理删除，
 * 因此这个缺口在正常路径上不会出现。
 */
@Table(value = "task_requirement_link", schema = "project")
public class TaskRequirementLinkEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long taskId;

    /** 需求标识（M07 的 {@code requirement.id}）。 */
    private Long requirementId;

    private Instant createdAt;

    private String createdBy;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public Long getRequirementId() {
        return requirementId;
    }

    public void setRequirementId(Long requirementId) {
        this.requirementId = requirementId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }
}
