package com.nexora.testcase.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 测试用例持久化实体，对应 {@code project.test_case}（{@code V901__test_case_core.sql}）。
 *
 * <p><strong>★ 两个「版本」列必须分清</strong>（{@code 02-domain-model.md} §2.1.2，
 * 本模块最易混淆的一处命名）：
 *
 * <table border="1">
 *   <caption>两个版本列</caption>
 *   <tr><th>列</th><th>字段</th><th>语义</th><th>何时 +1</th></tr>
 *   <tr><td>{@code version}</td><td>{@code version}</td>
 *       <td><strong>乐观锁</strong></td><td><strong>每次 UPDATE 都 +1</strong></td></tr>
 *   <tr><td>{@code current_version_no}</td><td>{@code currentVersionNo}</td>
 *       <td><strong>业务版本号</strong></td>
 *       <td><strong>仅在关键变更时 +1</strong>（D4b）</td></tr>
 * </table>
 *
 * <p><strong>{@code current_version_no} 是一处刻意的冗余</strong>
 * （{@code 02-domain-model.md} §7.4）：它应当等于
 * {@code MAX(test_case_version.version_no)}。落列的理由是「取最新版号」是列表页与详情的
 * 必读字段，每次都 {@code MAX()} 聚合会让查询变重；
 * <strong>代价是它可能不一致</strong>——因此
 * {@code TestCaseVersionRepository.findCasesWithVersionNoDrift} 的巡检
 * <strong>不是可选的</strong>。
 *
 * <p><strong>{@code expected_result} 是用例级的，与 {@code test_case_step.expected_result}
 * 同名不同物</strong>（§2.1.1）：前者可空，后者必填。
 *
 * <p><strong>{@code priority} 存 M04 的字典 item code</strong>（不是枚举），
 * 可空。读取侧<strong>只校验格式、不校验「是否在字典里」</strong>——
 * 租户删掉某个字典项之后，旧用例仍要能加载出来。
 *
 * <p><strong>没有特殊类型列</strong>：本表没有 {@code jsonb}
 * （jsonb 在 {@code test_case_version.snapshot}）。
 */
@Table(value = "test_case", schema = "project")
public class TestCaseEntity {

    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户隔离第一维；库层 {@code ck_test_case_tenant_positive} 要求正数。 */
    private Long tenantId;

    /** 所属 M06 项目；{@code NOT NULL} 且**不可变**。 */
    private Long projectId;

    /** 所属测试项目；{@code NOT NULL} 且**不可变**。 */
    private Long testProjectId;

    /** 所属套件，可为 {@code null}（未分组）。复合外键 {@code fk_test_case_suite} 的另一半。 */
    private Long testSuiteId;

    /** 用例编码，形如 {@code TC000123}，租户内唯一（{@code uk_test_case_code}）。 */
    private String code;

    /** 标题，{@code NOT NULL}，≤ 256 字符。 */
    private String title;

    /** 描述，可为 {@code null}，≤ 20000 字符。 */
    private String description;

    /** 前置条件，可为 {@code null}，≤ 20000 字符。**可能含测试账号与密码**。 */
    private String precondition;

    /** 用例级预期结果，可为 {@code null}，≤ 20000 字符。 */
    private String expectedResult;

    /** 四态之一：{@code DRAFT} / {@code ACTIVE} / {@code DEPRECATED} / {@code ARCHIVED}。 */
    private String status;

    /** M04 {@code PRIORITY} 字典的 item code，可为 {@code null}。 */
    private String priority;

    /** 用例类型：{@code FUNCTIONAL} / {@code API} / {@code PERFORMANCE} / {@code SMOKE}。 */
    private String caseType;

    /** 自动化状态：{@code MANUAL} / {@code AUTOMATED}。 */
    private String automationStatus;

    /** 关联的 M07 需求，可为 {@code null}。**跨模块不建外键**。 */
    private Long requirementId;

    /** 关联的 M08 任务 / 缺陷，可为 {@code null}。**跨模块不建外键**。 */
    private Long taskId;

    /** 乐观锁版本，每次 UPDATE +1。 */
    private Long version;

    /** 业务版本号，仅在关键变更时 +1；应等于 {@code MAX(test_case_version.version_no)}。 */
    private Integer currentVersionNo;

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

    public Long getTestProjectId() {
        return testProjectId;
    }

    public void setTestProjectId(Long testProjectId) {
        this.testProjectId = testProjectId;
    }

    public Long getTestSuiteId() {
        return testSuiteId;
    }

    public void setTestSuiteId(Long testSuiteId) {
        this.testSuiteId = testSuiteId;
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

    public String getPrecondition() {
        return precondition;
    }

    public void setPrecondition(String precondition) {
        this.precondition = precondition;
    }

    public String getExpectedResult() {
        return expectedResult;
    }

    public void setExpectedResult(String expectedResult) {
        this.expectedResult = expectedResult;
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

    public String getCaseType() {
        return caseType;
    }

    public void setCaseType(String caseType) {
        this.caseType = caseType;
    }

    public String getAutomationStatus() {
        return automationStatus;
    }

    public void setAutomationStatus(String automationStatus) {
        this.automationStatus = automationStatus;
    }

    public Long getRequirementId() {
        return requirementId;
    }

    public void setRequirementId(Long requirementId) {
        this.requirementId = requirementId;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public Integer getCurrentVersionNo() {
        return currentVersionNo;
    }

    public void setCurrentVersionNo(Integer currentVersionNo) {
        this.currentVersionNo = currentVersionNo;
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
