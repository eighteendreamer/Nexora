package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 单个版本（读模型，<strong>含快照</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.3。
 *
 * <p>⚠️ <strong>本视图是唯一对外暴露 {@code snapshot} 的地方</strong>：
 * 它是「回看历史」这个需求的<strong>唯一正当出口</strong>——
 * 列表接口、事件载荷、审计明细<strong>一律不带它</strong>
 * （{@code 06-event-contract.md} §3.4 禁令 2）。
 *
 * <p>⚠️ <strong>{@code snapshot} 是 JSON 文本</strong>而不是结构化对象：
 * 服务端<strong>不解析</strong>它——快照的字段集合会随用例字段演进
 * （{@code 01-module-design.md} §4.4 D4a），服务端解析会让「加一个用例字段」
 * 变成「必须同时改快照的解析代码」。原样返回文本，由前端按需渲染。
 *
 * @param versionNo     业务版本号
 * @param changeSummary 变更摘要，可为 {@code null}
 * @param snapshot      快照 JSON 文本（对象）
 * @param createdAt     创建时间
 * @param createdByName 创建人姓名，可为 {@code null}
 */
public record TestCaseVersionDetailView(
        int versionNo,
        String changeSummary,
        String snapshot,
        Instant createdAt,
        String createdByName) {
}
