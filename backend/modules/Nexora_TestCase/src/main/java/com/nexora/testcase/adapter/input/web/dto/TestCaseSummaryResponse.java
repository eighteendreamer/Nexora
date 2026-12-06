package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseSummaryView;
import java.time.Instant;

/**
 * 用例列表项响应（项目内视图 / 池视图 / 测试项目内视图<strong>共用</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2 / §4.3 / §5.2。
 *
 * <p>⚠️ <strong>不含用例正文</strong>（描述 / 前置条件 / 预期结果 / 步骤）：
 * 列表项不承载内容。这也让列表查询不必 JOIN 步骤表。
 *
 * <p>⚠️ <strong>{@code governor} 在每个列表项上都有</strong>
 * （O-25 的教训）：M09 的前端有「选一个项目/套件 → 判断我能不能在里面建用例」
 * 这类交互。若它只在详情接口返回，前端就要<strong>为每个候选项目各调一次详情</strong>
 * ——把 O(1) 的判定变成 O(n) 个请求。
 *
 * @param id              用例标识
 * @param code            用例编码
 * @param projectId       所属 M06 项目
 * @param testProjectId   所属测试项目
 * @param testProjectName 测试项目名，可为 {@code null}
 * @param testSuiteId     所属套件，可为 {@code null}
 * @param testSuiteName   套件名，可为 {@code null}
 * @param title           标题
 * @param status          状态
 * @param priority        优先级 item code，可为 {@code null}
 * @param priorityLabel   优先级显示标签，可为 {@code null}
 * @param requirementId   关联需求，可为 {@code null}
 * @param taskId          关联任务，可为 {@code null}
 * @param versionNo       业务版本号
 * @param version         乐观锁版本（客户端写请求必须回传）
 * @param governor        当前用户在该项目内是否治理者
 * @param updatedAt       更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TestCaseSummaryResponse(
        long id,
        String code,
        long projectId,
        long testProjectId,
        String testProjectName,
        Long testSuiteId,
        String testSuiteName,
        String title,
        String status,
        String priority,
        String priorityLabel,
        Long requirementId,
        Long taskId,
        int versionNo,
        long version,
        boolean governor,
        Instant updatedAt,
        String caseType,
        String automationStatus) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseSummaryResponse(
            long id,
            String code,
            long projectId,
            long testProjectId,
            String testProjectName,
            Long testSuiteId,
            String testSuiteName,
            String title,
            String status,
            String priority,
            String priorityLabel,
            Long requirementId,
            Long taskId,
            int versionNo,
            long version,
            boolean governor,
            Instant updatedAt) {
        this(id, code, projectId, testProjectId, testProjectName, testSuiteId, testSuiteName,
                title, status, priority, priorityLabel, requirementId, taskId, versionNo, version,
                governor, updatedAt, "FUNCTIONAL", "MANUAL");
    }

    /**
     * 由读模型构造。
     */
    public static TestCaseSummaryResponse from(TestCaseSummaryView view) {
        return new TestCaseSummaryResponse(
                view.id(),
                view.code(),
                view.projectId(),
                view.testProjectId(),
                view.testProjectName(),
                view.testSuiteId(),
                view.testSuiteName(),
                view.title(),
                view.status(),
                view.priority(),
                view.priorityLabel(),
                view.requirementId(),
                view.taskId(),
                view.versionNo(),
                view.version(),
                view.governor(),
                view.updatedAt(),
                view.caseType(),
                view.automationStatus());
    }
}
