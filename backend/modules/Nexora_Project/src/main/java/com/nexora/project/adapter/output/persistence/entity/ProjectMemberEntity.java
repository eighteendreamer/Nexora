package com.nexora.project.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 项目成员持久化实体，对应 {@code project.project_member}。
 *
 * <p><strong>{@code departmentId} 与 {@code departmentPath} 必须成对</strong>：
 * 库层 {@code ck_project_member_department_pair} 要求
 * {@code (department_id IS NULL) = (department_path IS NULL)}，
 * 因此刷新部门快照时必须两个字段一起写（含一起写 {@code NULL}）。
 *
 * <p>{@code memberStatus} / {@code leftReason} 同样受 CHECK 约束：
 * {@code INACTIVE} 时 {@code left_at} 与 {@code left_reason} 都必须有值。
 */
@Table(value = "project_member", schema = "project")
public class ProjectMemberEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    private Long tenantId;

    private Long projectId;

    /** 成员身份锚定员工，而不是账号。 */
    private Long employeeId;

    /** 关联账号标识（IAM 用户主键的字符串形式），可为 {@code null}。 */
    private String userId;

    /** {@code OWNER} / {@code MEMBER} / {@code VIEWER}。 */
    private String memberRole;

    /** {@code ACTIVE} / {@code INACTIVE}。 */
    private String memberStatus;

    private Long departmentId;

    /** 部门物化路径快照，形如 {@code /1/5/}（首尾都带斜杠）。 */
    private String departmentPath;

    private Instant joinedAt;

    private Instant leftAt;

    /** {@code RESIGNED} / {@code REMOVED} / {@code DISABLED}。 */
    private String leftReason;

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

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public void setEmployeeId(Long employeeId) {
        this.employeeId = employeeId;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getMemberRole() {
        return memberRole;
    }

    public void setMemberRole(String memberRole) {
        this.memberRole = memberRole;
    }

    public String getMemberStatus() {
        return memberStatus;
    }

    public void setMemberStatus(String memberStatus) {
        this.memberStatus = memberStatus;
    }

    public Long getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(Long departmentId) {
        this.departmentId = departmentId;
    }

    public String getDepartmentPath() {
        return departmentPath;
    }

    public void setDepartmentPath(String departmentPath) {
        this.departmentPath = departmentPath;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }

    public void setJoinedAt(Instant joinedAt) {
        this.joinedAt = joinedAt;
    }

    public Instant getLeftAt() {
        return leftAt;
    }

    public void setLeftAt(Instant leftAt) {
        this.leftAt = leftAt;
    }

    public String getLeftReason() {
        return leftReason;
    }

    public void setLeftReason(String leftReason) {
        this.leftReason = leftReason;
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
