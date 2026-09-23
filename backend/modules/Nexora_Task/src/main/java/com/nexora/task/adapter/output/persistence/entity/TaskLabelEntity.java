package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 任务 ↔ 项目标签关联持久化实体，对应 {@code project.task_label}
 * （{@code V802__task_link_and_worklog.sql}）。
 *
 * <p>多对多，<strong>不独立成聚合</strong>：领域侧的仓储只返回 / 接收
 * {@code List<Long>}（标签 id）。
 *
 * <p><strong>标签的定义在 M06</strong>（{@code project.project_label}，项目内私有）；
 * M08 只存 {@code label_id}。不建到 {@code project.project_label} 的外键（跨模块）：
 * 标签被 M06 删除后本表会留下孤儿行 → <strong>读时容错</strong>（显示「标签已删除」）。
 */
@Table(value = "task_label", schema = "project")
public class TaskLabelEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long taskId;

    /** 标签标识（M06 的 {@code project_label.id}）。 */
    private Long labelId;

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

    public Long getLabelId() {
        return labelId;
    }

    public void setLabelId(Long labelId) {
        this.labelId = labelId;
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
