package com.nexora.testcase.application.command;

/**
 * 创建测试项目的命令（对应 {@code POST /api/v1/projects/{projectId}/test-projects}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.1。
 *
 * <p><strong>没有 {@code status} 参数</strong>：新测试项目恒为 {@code ACTIVE}——
 * 「创建即归档」没有意义（{@code 02-domain-model.md} §4.2）。
 *
 * @param projectId   所属 M06 项目（必须可见且可写）
 * @param name        名称（必填，去空白后 1–128；同一项目内唯一）
 * @param description 描述，可为 {@code null}（≤ 2000）
 */
public record CreateTestProjectCommand(
        long projectId,
        String name,
        String description) {
}
