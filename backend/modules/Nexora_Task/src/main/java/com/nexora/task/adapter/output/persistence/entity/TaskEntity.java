package com.nexora.task.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 任务持久化实体，对应 {@code project.task}（{@code V800__task_core_tables.sql}）。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline（默认开启）自动转换，因此字段名必须与
 * {@code V800} 的列名逐一对齐。
 *
 * <p><strong>列类型到字段类型的对应</strong>：{@code bigserial} → {@code Long}、
 * {@code timestamptz} → {@code Instant}、{@code date} → {@code LocalDate}、
 * {@code smallint} → {@code Integer}、{@code numeric(7,2)} → {@code BigDecimal}。
 * 可空列一律用包装类型——用原始类型会让「没查到」与「值为 0」无法区分，
 * 而 {@code parent_id} / {@code assignee_employee_id} / {@code completed_at} 等确实可能为 {@code NULL}。
 *
 * <p><strong>枚举存名字而不是 {@code ordinal}</strong>：库层 {@code ck_task_type} /
 * {@code ck_task_status} 按字符串校验，且枚举顺序将来可能调整——存序号会让
 * 「加一个枚举值」变成静默的数据错位。{@code priority} 存的是 M04 {@code PRIORITY}
 * 字典的 item code（不是枚举）。
 *
 * <p><strong>{@code path} 的中间态</strong>：创建走「两步插入」，
 * 第一步写入占位值 {@code /0/}（库层 {@code ck_task_path_format} 允许它），
 * 第二步在同一事务内回填真实路径。因此本实体上的 {@code path} 在写入过程中
 * 会出现两个不同的值，这是刻意的，不是写错。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb} / 数组 / {@code inet}
 * （{@code 03-database-design.md} §2.4），因此不需要 {@code TypeHandler}。
 */
@Table(value = "task", schema = "project")
public class TaskEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_task_tenant_positive} 要求正数，且**无默认值**。 */
    private Long tenantId;

    /** 项目归属；{@code NOT NULL}（任务必然属于一个项目）。 */
    private Long projectId;

    /** 任务编码，租户内唯一（{@code uk_task_code}），由后端生成。 */
    private String code;

    private String title;

    /** Markdown 纯文本，可为 {@code null}，≤ 20000 字符。 */
    private String description;

    /** {@code TASK} / {@code BUG} / {@code INCIDENT} / {@code IMPROVEMENT} / {@code TECHNICAL_DEBT}。 */
    private String taskType;

    /** 7 态之一：{@code TODO} / {@code IN_PROGRESS} / {@code REVIEW} / {@code DONE} / {@code CANCELLED} / {@code REOPENED} / {@code VERIFIED}。 */
    private String status;

    /** M04 {@code PRIORITY} 字典的 item code，可为 {@code null}。 */
    private String priority;

    private Long parentId;

    /** 物化路径，形如 {@code /12/45/}（首尾都有斜杠，末段是自身 id）。 */
    private String path;

    /** 深度（0–2，库层 {@code ck_task_depth_range}）；与 {@code parentId} 是否为空双向蕴含。 */
    private Integer depth;

    private Long assigneeEmployeeId;

    /** 报告人的**员工标识**（默认 = 创建者），与 {@code createdBy} 不是同一标识空间。 */
    private Long reporterEmployeeId;

    private Long cycleId;

    private LocalDate dueDate;

    private BigDecimal estimatedHours;

    private Instant completedAt;

    private Instant cancelledAt;

    private String cancelledReason;

    /** 重新打开时间（历史事实：{@code REOPENED → IN_PROGRESS} 后保留）。 */
    private Instant reopenedAt;

    private String reopenReason;

    private Instant verifiedAt;

    private Long verifiedByEmployeeId;

    /** 乐观锁版本。递增由仓储在 SQL 里完成，不在 Java 里预增。 */
    private Long version;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    private String severity;

    private String resolution;

    private String environment;

    private String reproductionSteps;

    private Integer storyPoints;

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

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTaskType() {
        return taskType;
    }

    public void setTaskType(String taskType) {
        this.taskType = taskType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public Long getParentId() {
        return parentId;
    }

    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public Integer getDepth() {
        return depth;
    }

    public void setDepth(Integer depth) {
        this.depth = depth;
    }

    public Long getAssigneeEmployeeId() {
        return assigneeEmployeeId;
    }

    public void setAssigneeEmployeeId(Long assigneeEmployeeId) {
        this.assigneeEmployeeId = assigneeEmployeeId;
    }

    public Long getReporterEmployeeId() {
        return reporterEmployeeId;
    }

    public void setReporterEmployeeId(Long reporterEmployeeId) {
        this.reporterEmployeeId = reporterEmployeeId;
    }

    public Long getCycleId() {
        return cycleId;
    }

    public void setCycleId(Long cycleId) {
        this.cycleId = cycleId;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public BigDecimal getEstimatedHours() {
        return estimatedHours;
    }

    public void setEstimatedHours(BigDecimal estimatedHours) {
        this.estimatedHours = estimatedHours;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public String getCancelledReason() {
        return cancelledReason;
    }

    public void setCancelledReason(String cancelledReason) {
        this.cancelledReason = cancelledReason;
    }

    public Instant getReopenedAt() {
        return reopenedAt;
    }

    public void setReopenedAt(Instant reopenedAt) {
        this.reopenedAt = reopenedAt;
    }

    public String getReopenReason() {
        return reopenReason;
    }

    public void setReopenReason(String reopenReason) {
        this.reopenReason = reopenReason;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(Instant verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public Long getVerifiedByEmployeeId() {
        return verifiedByEmployeeId;
    }

    public void setVerifiedByEmployeeId(Long verifiedByEmployeeId) {
        this.verifiedByEmployeeId = verifiedByEmployeeId;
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

    public String getSeverity() {
        return severity;
    }

    public void setSeverity(String severity) {
        this.severity = severity;
    }

    public String getResolution() {
        return resolution;
    }

    public void setResolution(String resolution) {
        this.resolution = resolution;
    }

    public String getEnvironment() {
        return environment;
    }

    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public String getReproductionSteps() {
        return reproductionSteps;
    }

    public void setReproductionSteps(String reproductionSteps) {
        this.reproductionSteps = reproductionSteps;
    }

    public Integer getStoryPoints() {
        return storyPoints;
    }

    public void setStoryPoints(Integer storyPoints) {
        this.storyPoints = storyPoints;
    }
}
