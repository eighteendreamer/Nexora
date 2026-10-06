package com.nexora.testcase.application.query;

import java.time.Instant;

/**
 * 用例版本列表项（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。
 *
 * <p>⚠️ <strong>不含 {@code snapshot}</strong>：它是历史内容的完整副本
 * （可能含测试账号密码），且体积可能很大。需要某一版的快照时
 * 走单版本接口（{@code GET /versions/{versionNo}}），
 * 那里会走可见性校验。
 *
 * @param versionNo      业务版本号（**不是**乐观锁 {@code version}）
 * @param changeSummary  变更摘要，可为 {@code null}
 * @param createdAt      创建时间
 * @param createdByName  创建人姓名，可为 {@code null}
 */
public record TestCaseVersionView(
        int versionNo,
        String changeSummary,
        Instant createdAt,
        String createdByName) {
}
