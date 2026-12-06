package com.nexora.testcase.application.query;

import java.util.List;

/**
 * 用例详情（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4。
 *
 * <p>⚠️ <strong>本视图是唯一含用例正文的读模型</strong>
 * （{@code description} / {@code precondition} / {@code expectedResult} / 步骤内容）。
 * 它必须<strong>走可见性校验</strong>——这正是「正文只在详情接口出现」
 * 这条设计的原因：把正文放进列表项会让列表接口成为一条
 * <strong>无校验的正文读取路径</strong>。
 *
 * <p>⚠️ <strong>{@code allowedActions} 需要额外查一次步骤数</strong>
 * （{@code 04-api-contract.md} §4.4.1）：{@code activate} 的条件是
 * 「可写 <strong>且</strong> {@code status ∈ {DRAFT, DEPRECATED}} <strong>且</strong>
 * {@code steps.total >= 1}」。若不算步骤数，一条 0 步的草稿会拿到 {@code activate}，
 * 而用户点下去得到 409 —— <strong>界面给了后端不允许的操作</strong>。
 *
 * <p>⚠️ <strong>{@code allowedActions} 不是权限判定</strong>（与 M07 / M08 逐字同）：
 * 它表达的是「<strong>当前状态下业务上允许什么</strong>」，<strong>不含</strong>
 * 「用户有没有权限点」。权限由 {@code @RequiresPermission} 拦，<strong>两者都不能省</strong>：
 * 前端用 {@code allowedActions} 决定<strong>显示什么按钮</strong>，
 * 用权限点决定<strong>显示什么菜单</strong>。
 *
 * @param id              用例标识
 * @param code            用例编码
 * @param projectId       所属 M06 项目
 * @param testProjectId   所属测试项目
 * @param testProjectName 测试项目名，可为 {@code null}
 * @param testSuiteId     所属套件，可为 {@code null}（未分组）
 * @param testSuiteName   套件名，可为 {@code null}
 * @param title           标题
 * @param description     描述，可为 {@code null}
 * @param precondition    前置条件，可为 {@code null}
 * @param expectedResult  用例级预期结果，可为 {@code null}
 * @param status          状态
 * @param priority        优先级 item code，可为 {@code null}
 * @param priorityLabel   优先级显示标签，可为 {@code null}
 * @param requirementId   关联需求，可为 {@code null}
 * @param requirementTitle 需求标题，可为 {@code null}（需求模块不可用或已删除）
 * @param taskId          关联任务，可为 {@code null}
 * @param taskTitle       任务标题，可为 {@code null}
 * @param steps           步骤（含 {@code total}）
 * @param labelIds        标签标识列表
 * @param versionNo       业务版本号
 * @param version         乐观锁版本（客户端写请求必须回传）
 * @param governor        当前用户在该项目内是否治理者
 * @param allowedActions  当前状态下允许的动作（**由状态机唯一决定**）
 * @param createdAt       创建时间
 * @param createdByName   创建人姓名，可为 {@code null}
 * @param updatedAt       更新时间
 * @param updatedByName   更新人姓名，可为 {@code null}
 */
@SuppressWarnings("ParameterNumber")
public record TestCaseDetailView(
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
        TestCaseStepListView steps,
        List<Long> labelIds,
        int versionNo,
        long version,
        boolean governor,
        List<String> allowedActions,
        java.time.Instant createdAt,
        String createdByName,
        java.time.Instant updatedAt,
        String updatedByName,
        String caseType,
        String automationStatus) {

    @SuppressWarnings("ParameterNumber")
    public TestCaseDetailView(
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
            TestCaseStepListView steps,
            List<Long> labelIds,
            int versionNo,
            long version,
            boolean governor,
            List<String> allowedActions,
            java.time.Instant createdAt,
            String createdByName,
            java.time.Instant updatedAt,
            String updatedByName) {
        this(id, code, projectId, testProjectId, testProjectName, testSuiteId, testSuiteName,
                title, description, precondition, expectedResult, status, priority, priorityLabel,
                requirementId, requirementTitle, taskId, taskTitle, steps, labelIds, versionNo,
                version, governor, allowedActions, createdAt, createdByName, updatedAt,
                updatedByName, "FUNCTIONAL", "MANUAL");
    }

    /**
     * 构造并归一化集合字段。
     */
    public TestCaseDetailView {
        labelIds = labelIds == null ? List.of() : List.copyOf(labelIds);
        allowedActions = allowedActions == null ? List.of() : List.copyOf(allowedActions);
    }
}
