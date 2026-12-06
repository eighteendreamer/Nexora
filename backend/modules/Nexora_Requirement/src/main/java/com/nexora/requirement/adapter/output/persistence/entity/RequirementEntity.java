package com.nexora.requirement.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 需求持久化实体，对应 {@code project.requirement}。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline（默认开启）自动转换，因此字段名必须与
 * {@code V700__requirement_core_tables.sql} 的列名逐一对齐。
 *
 * <p><strong>列类型到字段类型的对应</strong>：{@code bigserial} → {@code Long}、
 * {@code timestamptz} → {@code Instant}、{@code date} → {@code LocalDate}、
 * {@code smallint} → {@code Integer}。可空列一律用包装类型——用原始类型会让
 * 「没查到」与「值为 0」无法区分，而 {@code parent_id} / {@code owner_employee_id}
 * 确实可能是 {@code NULL}。
 *
 * <p><strong>{@code requirementType} / {@code status} 存枚举名而不是 {@code ordinal}</strong>：
 * 库层 {@code ck_requirement_type} / {@code ck_requirement_status} 按字符串校验，
 * 且枚举顺序将来可能调整——存序号会让「加一个枚举值」变成静默的数据错位。
 * {@code priority} 存的是 M04 {@code PRIORITY} 字典的 item code（不是枚举）。
 *
 * <p><strong>{@code path} 的中间态</strong>：创建走「两步插入」（决策 D53），
 * 第一步写入占位值 {@code /0/}（库层 {@code ck_requirement_path_format} 允许它），
 * 第二步在同一事务内回填真实路径。因此本实体上的 {@code path} 在写入过程中
 * 会出现两个不同的值，这是刻意的，不是写错。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb} / 数组 / {@code inet}，
 * 因此不需要 {@code TypeHandler}（对比 {@link RequirementTemplateEntity}）。
 */
@Table(value = "requirement", schema = "project")
public class RequirementEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_requirement_tenant_positive} 要求正数，且**无默认值**。 */
    private Long tenantId;

    /** 项目归属；{@code DRAFT} 时可为 {@code null}（库层 {@code ck_requirement_project_required_after_draft}）。 */
    private Long projectId;

    /** 需求编码，租户内唯一（{@code uk_requirement_code}），由后端生成。 */
    private String code;

    private String title;

    /** Markdown 纯文本，可为 {@code null}，≤ 20000 字符。 */
    private String description;

    /** {@code EPIC} / {@code STORY} / {@code SUBTASK}。 */
    private String requirementType;

    /** 8 态之一：{@code DRAFT} / {@code SUBMITTED} / {@code REVIEWING} / {@code REJECTED} / {@code APPROVED} / {@code IN_PROGRESS} / {@code DONE} / {@code CANCELLED}。 */
    private String status;

    /** M04 {@code PRIORITY} 字典的 item code，可为 {@code null}。 */
    private String priority;

    private Long parentId;

    /** 物化路径，形如 {@code /12/45/}（首尾都有斜杠，末段是自身 id）。 */
    private String path;

    /** 深度（0–2，库层 {@code ck_requirement_depth_range}）；与 {@code parentId} 是否为空双向蕴含。 */
    private Integer depth;

    private Long ownerEmployeeId;

    private LocalDate dueDate;

    /** 创建者的**员工标识**（四眼原则比对用），与 {@code createdBy} 不是同一标识空间。 */
    private Long createdByEmployeeId;

    /** 首次提交时间（{@code resubmit} 不更新它，决策 D46）。 */
    private Instant submittedAt;

    /** 批准时间（历史事实，取消后仍保留）。 */
    private Instant approvedAt;

    private String rejectReason;

    private Instant completedAt;

    private Instant cancelledAt;

    private String cancelledReason;

    /** 乐观锁版本。递增由 SQL 的 {@code version = version + 1} 完成，不在 Java 里预增。 */
    private Long version;

    private Instant createdAt;

    private String createdBy;

    private Instant updatedAt;

    private String updatedBy;

    private String acceptanceCriteria;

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

    public String getRequirementType() {
        return requirementType;
    }

    public void setRequirementType(String requirementType) {
        this.requirementType = requirementType;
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

    public Long getOwnerEmployeeId() {
        return ownerEmployeeId;
    }

    public void setOwnerEmployeeId(Long ownerEmployeeId) {
        this.ownerEmployeeId = ownerEmployeeId;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public void setDueDate(LocalDate dueDate) {
        this.dueDate = dueDate;
    }

    public Long getCreatedByEmployeeId() {
        return createdByEmployeeId;
    }

    public void setCreatedByEmployeeId(Long createdByEmployeeId) {
        this.createdByEmployeeId = createdByEmployeeId;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(Instant submittedAt) {
        this.submittedAt = submittedAt;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public void setApprovedAt(Instant approvedAt) {
        this.approvedAt = approvedAt;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public void setRejectReason(String rejectReason) {
        this.rejectReason = rejectReason;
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

    public String getAcceptanceCriteria() {
        return acceptanceCriteria;
    }

    public void setAcceptanceCriteria(String acceptanceCriteria) {
        this.acceptanceCriteria = acceptanceCriteria;
    }

    public Integer getStoryPoints() {
        return storyPoints;
    }

    public void setStoryPoints(Integer storyPoints) {
        this.storyPoints = storyPoints;
    }
}
