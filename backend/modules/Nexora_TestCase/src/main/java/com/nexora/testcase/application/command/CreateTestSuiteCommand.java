package com.nexora.testcase.application.command;

/**
 * 创建测试套件的命令（对应 {@code POST /api/v1/test-projects/{id}/test-suites}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4。
 *
 * <p><strong>没有 {@code sortOrder} 参数</strong>：新套件的排序值 =
 * 同级最大 + 10（{@code TestSuite.nextSortOrder}）——让客户端传排序值
 * 会让「插入到中间」需要重排全组。
 *
 * <p><strong>没有 {@code path} / {@code depth} 参数</strong>：它们由
 * {@code TestSuiteHierarchyPolicy} 在事务内算出——让客户端传会让
 * 「树的结构」变成可被伪造的输入。
 *
 * @param testProjectId 所属测试项目（必须可写）
 * @param parentId      父套件，可为 {@code null}（根套件）
 * @param name          名称（必填，去空白后 1–128；同一父下唯一）
 */
public record CreateTestSuiteCommand(
        long testProjectId,
        Long parentId,
        String name) {
}
