package com.nexora.testcase.application.query;

/**
 * 用例步骤（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.4 的 {@code steps.items[]}。
 *
 * <p><strong>没有 {@code id}</strong>：步骤只接受整组替换，
 * 每次保存都会重新生成 id（{@code 02-domain-model.md} §6.1.1），
 * 因此对外暴露一个<strong>下一次保存就会失效</strong>的标识没有意义。
 *
 * @param stepNo         步骤序号（服务端重排，从 1 连续）
 * @param action         操作描述
 * @param testData       测试数据，可为 {@code null}
 * @param expectedResult 本步预期结果（**必填**）
 */
public record TestCaseStepView(
        int stepNo,
        String action,
        String testData,
        String expectedResult) {
}
