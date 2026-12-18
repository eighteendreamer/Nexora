package com.nexora.testcase.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.testcase.domain.TestCaseErrorCode;
import java.time.Instant;
import java.util.Objects;

/**
 * 测试执行轮次聚合根（{@code project.test_run}）。
 */
public class TestRun {

    /** 名称最大长度。 */
    public static final int NAME_MAX = 128;

    /** 环境字段最大长度。 */
    public static final int ENV_MAX = 64;

    private Long id;
    private final long tenantId;
    private final long projectId;
    private final long testProjectId;
    private final String name;
    private TestRunStatus status;
    private final String environment;
    private final String createdBy;
    private final Instant createdAt;
    private Instant completedAt;
    private Instant updatedAt;
    private long version;

    /**
     * 新建执行轮次（初始状态 {@link TestRunStatus#IN_PROGRESS}）。
     *
     * @param tenantId      租户标识
     * @param projectId     所属 M06 项目标识
     * @param testProjectId 所属测试项目标识
     * @param name          轮次名称
     * @param environment   执行环境，可为 {@code null}
     * @param createdBy     创建人
     * @param now           当前时刻
     */
    public TestRun(
            long tenantId,
            long projectId,
            long testProjectId,
            String name,
            String environment,
            String createdBy,
            Instant now) {
        if (tenantId <= 0 || projectId <= 0 || testProjectId <= 0) {
            throw new NexoraException(TestCaseErrorCode.TEST_PROJECT_NOT_FOUND, "测试项目上下文不合法");
        }
        this.tenantId = tenantId;
        this.projectId = projectId;
        this.testProjectId = testProjectId;
        this.name = normalizeName(name);
        this.environment = normalizeEnvironment(environment);
        this.status = TestRunStatus.IN_PROGRESS;
        this.createdBy = createdBy;
        this.createdAt = Objects.requireNonNull(now, "createdAt 不能为空");
        this.updatedAt = this.createdAt;
        this.version = 0L;
    }

    /**
     * 从持久化状态还原。
     *
     * @param id            标识
     * @param tenantId      租户标识
     * @param projectId     所属项目标识
     * @param testProjectId 所属测试项目标识
     * @param name          名称
     * @param status        状态
     * @param environment   环境
     * @param createdBy     创建人
     * @param createdAt     创建时间
     * @param completedAt   完成时间
     * @param updatedAt     更新时间
     * @param version       乐观锁版本
     * @return 聚合
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static TestRun restore(
            Long id,
            long tenantId,
            long projectId,
            long testProjectId,
            String name,
            TestRunStatus status,
            String environment,
            String createdBy,
            Instant createdAt,
            Instant completedAt,
            Instant updatedAt,
            long version) {
        TestRun run = new TestRun(tenantId, projectId, testProjectId, name, environment, createdBy, createdAt);
        run.id = id;
        run.status = Objects.requireNonNull(status, "status 不能为空");
        run.completedAt = completedAt;
        run.updatedAt = updatedAt == null ? createdAt : updatedAt;
        run.version = version;
        return run;
    }

    /**
     * 完结本执行轮次。
     *
     * @param now 当前时刻
     */
    public void transition(TestRunStatus next, Instant now) {
        Objects.requireNonNull(next, "status 不能为空");
        if (status.isTerminal() && status != next) {
            throw new NexoraException(TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID, "执行轮次已结束");
        }
        this.status = next;
        this.updatedAt = Objects.requireNonNull(now, "now 不能为空");
        if (next.isTerminal()) {
            this.completedAt = this.updatedAt;
        }
    }

    public void complete(Instant now) {
        if (this.status == TestRunStatus.COMPLETED) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_STATUS_TRANSITION_INVALID, "该执行轮次已完结，无需重复操作");
        }
        Instant ts = Objects.requireNonNull(now, "now 不能为空");
        this.status = TestRunStatus.COMPLETED;
        this.completedAt = ts;
        this.updatedAt = ts;
    }

    /**
     * 持久化成功后回写新版本。
     *
     * @param newVersion 新版本号
     */
    public void onPersisted(long newVersion) {
        this.version = newVersion;
    }

    /**
     * 是否已完结。
     *
     * @return 已完结返回 {@code true}
     */
    public boolean isCompleted() {
        return this.status == TestRunStatus.COMPLETED;
    }

    private static String normalizeName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(TestCaseErrorCode.TEST_CASE_TITLE_REQUIRED, "执行轮次名称不能为空");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > NAME_MAX) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TITLE_TOO_LONG,
                    "执行轮次名称不能超过 " + NAME_MAX + " 个字符");
        }
        return trimmed;
    }

    private static String normalizeEnvironment(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > ENV_MAX) {
            throw new NexoraException(
                    TestCaseErrorCode.TEST_CASE_TEXT_TOO_LONG,
                    "测试环境名称不能超过 " + ENV_MAX + " 个字符");
        }
        return trimmed;
    }

    public Long id() {
        return id;
    }

    public long tenantId() {
        return tenantId;
    }

    public long projectId() {
        return projectId;
    }

    public long testProjectId() {
        return testProjectId;
    }

    public String name() {
        return name;
    }

    public TestRunStatus status() {
        return status;
    }

    public String environment() {
        return environment;
    }

    public String createdBy() {
        return createdBy;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant completedAt() {
        return completedAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }
}
