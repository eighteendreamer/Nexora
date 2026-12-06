package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 用例列表项（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2 / §4.3 / §5.2。
 *
 * <p>⚠️ <strong>{@code governor} 必须在<strong>每个列表项</strong>上返回</strong>
 * （{@code 04-api-contract.md} §4.4.2，O-25 的教训）：
 * M09 的前端有「选一个项目/套件 → 判断我能不能在里面建用例」这类交互
 * （如「从池视图快捷创建到某项目」）。若 {@code governor} 只在详情接口返回，
 * 前端就要<strong>为每个候选项目各调一次详情</strong>——
 * 把 O(1) 的判定变成 O(n) 个请求。
 *
 * <p><strong>代价如实登记</strong>：治理者是<strong>用户级事实</strong>，
 * 却在每一条列表项上重复。M08 那里这是 O-25 的修复代价；
 * <strong>M09 直接沿用，不再重复这个错误</strong>。
 *
 * <p>⚠️ <strong>不含用例正文</strong>（描述 / 前置条件 / 预期结果 / 步骤）：
 * 列表项不承载内容，需要内容的一方走详情接口
 * （那里会走可见性校验）。这也让列表查询不必 JOIN 步骤表。
 *
 * @param id             用例标识
 * @param code           用例编码
 * @param projectId      所属 M06 项目
 * @param testProjectId  所属测试项目
 * @param testProjectName 测试项目名，可为 {@code null}（已删除或不可解析）
 * @param testSuiteId    所属套件，可为 {@code null}（未分组）
 * @param testSuiteName  套件名，可为 {@code null}
 * @param title          标题
 * @param status         状态
 * @param priority       优先级 item code，可为 {@code null}
 * @param priorityLabel  优先级显示标签，可为 {@code null}（字典不可用或值未知）
 * @param requirementId  关联需求，可为 {@code null}
 * @param taskId         关联任务，可为 {@code null}
 * @param versionNo      业务版本号
 * @param version        乐观锁版本（客户端写请求必须回传）
 * @param governor       当前用户在该项目内是否治理者（**每个列表项都要有**）
 * @param updatedAt      更新时间
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TestCaseSummaryView(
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
    public TestCaseSummaryView(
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
}
