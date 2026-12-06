package com.nexora.testcase.application.command;

import java.util.List;

/**
 * 创建测试用例的命令（对应 {@code POST /api/v1/test-projects/{id}/test-cases}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。
 *
 * <p><strong>新用例恒为 {@code DRAFT}</strong>，{@code version = 0}、
 * {@code currentVersionNo = 0}——<strong>没有 {@code status} 参数</strong>：
 * 允许「创建即 ACTIVE」会让「至少 1 个步骤」这个前提被绕过
 * （{@code 02-domain-model.md} §2.3）。
 *
 * <p><strong>{@code DRAFT} 允许 0 个步骤</strong>：真实用法是「先建个空壳记下来，
 * 回头补」。「至少 1 步」是 {@code ACTIVE} 的门槛，不是创建的门槛。
 *
 * <p><strong>编码由后端生成</strong>（{@code TC000123}），因此命令里没有 {@code code}——
 * 让客户端传编码会让「唯一性」变成客户端要负责的事。
 *
 * <p><strong>没有 {@code projectId}</strong>（{@code 04-api-contract.md} §4.1 的路径里也没有它）：
 * 它由<strong>服务端从测试项目推导</strong>（{@code test_project.project_id}）。
 * 让客户端传会让「A 项目的用例挂到 B 项目的测试项目下」成为可能——
 * 而可见性、标签集合、项目角色全部按 {@code projectId} 判定，
 * 于是这条用例会出现在<strong>两套可见性判定</strong>下，且不报错。
 *
 * <p><strong>编码由后端生成</strong>（{@code TC000123}），因此命令里没有 {@code code}——
 * 让客户端传编码会让「唯一性」变成客户端要负责的事。
 *
 * @param testProjectId  所属 M09 测试项目（必须可写；**项目由它推导**）
 * @param testSuiteId    所属套件，可为 {@code null}（未分组）
 * @param title          标题（必填，去空白后 1–256）
 * @param description    描述，可为 {@code null}（≤ 20000）
 * @param precondition   前置条件，可为 {@code null}（≤ 20000）。⚠️ **常含测试账号密码**
 * @param expectedResult 用例级预期结果，可为 {@code null}（≤ 20000）
 * @param priority       M04 {@code PRIORITY} 字典的 item code，可为 {@code null}
 * @param steps          初始步骤，可为 {@code null} 或空（{@code DRAFT} 允许 0 步）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateTestCaseCommand(
        long testProjectId,
        Long testSuiteId,
        String title,
        String description,
        String precondition,
        String expectedResult,
        String priority,
        List<StepInput> steps,
        String caseType,
        String automationStatus) {

    @SuppressWarnings("checkstyle:ParameterNumber")
    public CreateTestCaseCommand(
            long testProjectId,
            Long testSuiteId,
            String title,
            String description,
            String precondition,
            String expectedResult,
            String priority,
            List<StepInput> steps) {
        this(testProjectId, testSuiteId, title, description, precondition, expectedResult,
                priority, steps, null, null);
    }

    /**
     * 步骤输入（<strong>不含 {@code stepNo}</strong>）。
     *
     * <p>序号由服务端按列表顺序重排（{@code TestCaseStepList} 的构造器）——
     * 让客户端传序号会让「序号连续」这条不变式变成可被伪造的输入。
     *
     * @param action         操作描述（必填，1–2000）
     * @param testData       测试数据，可为 {@code null}（≤ 2000）
     * @param expectedResult 本步预期结果（**必填**，1–2000）
     */
    public record StepInput(
            String action,
            String testData,
            String expectedResult) {
    }
}
