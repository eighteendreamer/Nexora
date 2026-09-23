package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 工时明细持久化实体，对应 {@code project.task_work_log}
 * （{@code V802__task_link_and_worklog.sql}）。
 *
 * <p><strong>可改可删</strong>（与只追加的变更记录相反），因此有 {@code version}
 * 乐观锁。{@code hours} 是 {@code numeric(5,2)} → {@code BigDecimal}：
 * 用 {@code double} 会在 {@code SUM} 汇总时累积二进制浮点误差。
 *
 * <p><strong>允许同一人同一天同一任务多条</strong>（决策 D24）：库层刻意不加
 * {@code UNIQUE (task_id, employee_id, work_date)}。
 *
 * <p>{@code work_date <= 今天} 的校验<strong>不在库层</strong>（{@code CURRENT_DATE}
 * 是非 IMMUTABLE 表达式，{@code pg_dump} 恢复会失败），由
 * {@code TaskWorkLogPolicy} 承担。
 */
@Table(value = "task_work_log", schema = "project")
public class TaskWorkLogEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long taskId;

    private Long employeeId;

    private LocalDate workDate;

    /** 单条工时 {@code (0, 24]}，库层 {@code ck_task_work_log_hours}。 */
    private BigDecimal hours;

    /** 备注，≤ 500 字符。 */
    private String note;

    /** 乐观锁版本。递增由仓储在 SQL 里完成。 */
    private Long version;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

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

    public Long getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(Long employeeId) {
        this.employeeId = employeeId;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public void setWorkDate(LocalDate workDate) {
        this.workDate = workDate;
    }

    public BigDecimal getHours() {
        return hours;
    }

    public void setHours(BigDecimal hours) {
        this.hours = hours;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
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

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }
}
