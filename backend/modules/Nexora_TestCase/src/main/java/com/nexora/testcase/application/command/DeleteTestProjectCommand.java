package com.nexora.testcase.application.command;

/**
 * 删除测试项目的命令（对应 {@code DELETE /api/v1/test-projects/{id}}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。<strong>高危 + 二次确认</strong>。
 *
 * <p>⚠️ <strong>本操作<u>不</u>级联删除套件</strong>：
 * 测试项目下还有套件时会被拒绝（{@code TEST_PROJECT_NOT_EMPTY}）——
 * 一次级联删掉几百条用例是用户无法预览的破坏。
 *
 * @param confirmed 是否已二次确认（{@code true} 才放行；缺省或 {@code false} → 428）
 */
public record DeleteTestProjectCommand(
        Boolean confirmed) {
}
