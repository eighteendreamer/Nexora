package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseDetailView;
import com.nexora.testcase.application.query.TestCaseStepListView;
import com.nexora.testcase.application.query.TestCaseStepView;
import java.time.Instant;
import java.util.List;

/**
 * 用例详情响应（{@code GET /api/v1/test-cases/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p>⚠️ <strong>本响应是唯一含用例正文的读模型</strong>
 * （描述 / 前置条件 / 预期结果 / 步骤内容）——它<strong>必须</strong>走可见性校验。
 *
 * <p>⚠️ <strong>{@code allowedActions} 需要额外查一次步骤数</strong>：
 * {@code activate} 的条件是「可写 <strong>且</strong> 状态允许 <strong>且</strong>
 * {@code steps.total >= 1}」。若不算步骤数，一条 0 步的草稿会拿到 {@code activate}，
 * 而用户点下去得到 409 —— <strong>界面给了后端不允许的操作</strong>。
 *
 * @param id              用例标识
 * @param code            用例编码
 * @param projectId       所属 M06 项目
 * @param testProjectId   所属测试项目
 * @param testProjectName 测试项目名，可为 {@code null}
 * @param testSuiteId     所属套件，可为 {@code null}
 * @param testSuiteName   套件名，可为 {@code null}
 * @param title           标题
 * @param description     描述，可为 {@code null}
 * @param precondition    前置条件，可为 {@code null}
 * @param expectedResult  用例级预期结果，可为 {@code null}
 * @param status          状态
 * @param priority        优先级 item code，可为 {@code null}
 * @param priorityLabel   优先级显示标签，可为 {@code null}
 * @param requirementId   关联需求，可为 {@code null}
 * @param requirementTitle 需求标题，可为 {@code null}
 * @param taskId          关联任务，可为 {@code null}
 * @param taskTitle       任务标题，可为 {@code null}
 * @param steps           步骤（含 {@code total}）
 * @param labelIds        标签标识列表
 * @param versionNo       业务版本号
 * @param version         乐观锁版本
 * @param governor        当前用户在该项目内是否治理者
 * @param allowedActions  当前状态下允许的动作
 * @param createdAt       创建时间
 * @param createdByName   创建人姓名，可为 {@code null}
 * @param updatedAt       更新时间
 * @param updatedByName   更新人姓名，可为 {@code null}
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TestCaseDetailResponse(
        long id,
        String code,
        long projectId,
        long testProjectId,
        String testProjectName,
        Long testSuiteId,
        String testSuiteName,
        String title,
        String description,
        String precondition,
        String expectedResult,
        String status,
        String priority,
        String priorityLabel,
        Long requirementId,
        String requirementTitle,
        Long taskId,
        String taskTitle,
        StepListResponse steps,
        List<Long> labelIds,
        int versionNo,
        long version,
        boolean governor,
        List<String> allowedActions,
        Instant createdAt,
        String createdByName,
        Instant updatedAt,
        String updatedByName,
        String caseType,
        String automationStatus) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public TestCaseDetailResponse(
            long id,
            String code,
            long projectId,
            long testProjectId,
            String testProjectName,
            Long testSuiteId,
            String testSuiteName,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String status,
            String priority,
            String priorityLabel,
            Long requirementId,
            String requirementTitle,
            Long taskId,
            String taskTitle,
            StepListResponse steps,
            List<Long> labelIds,
            int versionNo,
            long version,
            boolean governor,
            List<String> allowedActions,
            Instant createdAt,
            String createdByName,
            Instant updatedAt,
            String updatedByName) {
        this(id, code, projectId, testProjectId, testProjectName, testSuiteId, testSuiteName,
                title, description, precondition, expectedResult, status, priority, priorityLabel,
                requirementId, requirementTitle, taskId, taskTitle, steps, labelIds, versionNo,
                version, governor, allowedActions, createdAt, createdByName, updatedAt,
                updatedByName, "FUNCTIONAL", "MANUAL");
    }

    /**
     * 由读模型构造。
     */
    public static TestCaseDetailResponse from(TestCaseDetailView view) {
        return new TestCaseDetailResponse(
                view.id(),
                view.code(),
                view.projectId(),
                view.testProjectId(),
                view.testProjectName(),
                view.testSuiteId(),
                view.testSuiteName(),
                view.title(),
                view.description(),
                view.precondition(),
                view.expectedResult(),
                view.status(),
                view.priority(),
                view.priorityLabel(),
                view.requirementId(),
                view.requirementTitle(),
                view.taskId(),
                view.taskTitle(),
                StepListResponse.from(view.steps()),
                view.labelIds(),
                view.versionNo(),
                view.version(),
                view.governor(),
                view.allowedActions(),
                view.createdAt(),
                view.createdByName(),
                view.updatedAt(),
                view.updatedByName(),
                view.caseType(),
                view.automationStatus());
    }

    /**
     * 步骤列表。
     *
     * <p>⚠️ 字段名是 {@code items} 而<strong>不是</strong> {@code records}：
     * <strong>嵌套集合用 {@code items}、普通分页列表用 {@code records}</strong>
     * （M08 的 D60 结论，两个名字<strong>并存</strong>，不是二选一）。
     *
     * @param items 步骤列表
     * @param total 步骤总数（与 {@code items.size()} 相等——本接口不分页）
     */
    public record StepListResponse(List<StepResponse> items, int total) {

        /**
         * 由读模型构造。
         *
         * @param view 读模型
         * @return 响应
         */
        public static StepListResponse from(TestCaseStepListView view) {
            return new StepListResponse(
                    view.items().stream().map(StepResponse::from).toList(),
                    view.total());
        }
    }

    /**
     * 步骤。
     *
     * <p><strong>没有 {@code id}</strong>：步骤只接受整组替换，
     * 每次保存都会重新生成 id，对外暴露一个「下一次保存就会失效」的标识没有意义。
     *
     * @param stepNo         步骤序号
     * @param action         操作描述
     * @param testData       测试数据，可为 {@code null}
     * @param expectedResult 本步预期结果（**必填**）
     */
    public record StepResponse(
            int stepNo,
            String action,
            String testData,
            String expectedResult) {

        /**
         * 由读模型构造。
         *
         * @param view 读模型
         * @return 响应
         */
        public static StepResponse from(TestCaseStepView view) {
            return new StepResponse(
                    view.stepNo(), view.action(), view.testData(), view.expectedResult());
        }
    }
}
