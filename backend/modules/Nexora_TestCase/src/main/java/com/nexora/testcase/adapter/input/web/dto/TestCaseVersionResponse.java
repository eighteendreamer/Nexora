package com.nexora.testcase.adapter.input.web.dto;

import com.nexora.testcase.application.query.TestCaseVersionDetailView;
import com.nexora.testcase.application.query.TestCaseVersionView;
import java.time.Instant;

/**
 * 用例版本响应（{@code GET /api/v1/test-cases/{id}/versions}）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.2。
 *
 * <p>⚠️ <strong>不含 {@code snapshot}</strong>：它是历史内容的完整副本
 * （可能含测试账号密码，且体积可能很大），放进列表会让一次
 * 「看看改过几次」的请求<strong>拉回几十 MB</strong>。
 * 需要某一版的快照时走 {@code GET /versions/{versionNo}}。
 *
 * @param versionNo     业务版本号（**不是**乐观锁 {@code version}）
 * @param changeSummary 变更摘要，可为 {@code null}
 * @param createdAt     创建时间
 * @param createdByName 创建人姓名，可为 {@code null}
 */
public record TestCaseVersionResponse(
        int versionNo,
        String changeSummary,
        Instant createdAt,
        String createdByName) {

    /**
     * 由读模型构造。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TestCaseVersionResponse from(TestCaseVersionView view) {
        return new TestCaseVersionResponse(
                view.versionNo(), view.changeSummary(), view.createdAt(), view.createdByName());
    }

    /**
     * 单个版本响应（<strong>含快照</strong>）。
     *
     * <p>⚠️ <strong>{@code snapshot} 是 JSON 文本</strong>而不是结构化对象：
     * 服务端<strong>不解析</strong>它——快照的字段集合会随用例字段演进，
     * 解析会让「加一个用例字段」变成「必须同时改快照的解析代码」。
     *
     * @param versionNo     业务版本号
     * @param changeSummary 变更摘要，可为 {@code null}
     * @param snapshot      快照 JSON 文本（对象）
     * @param createdAt     创建时间
     * @param createdByName 创建人姓名，可为 {@code null}
     */
    public record Detail(
            int versionNo,
            String changeSummary,
            String snapshot,
            Instant createdAt,
            String createdByName) {

        /**
         * 由读模型构造。
         *
         * @param view 读模型
         * @return 响应
         */
        public static Detail from(TestCaseVersionDetailView view) {
            return new Detail(
                    view.versionNo(),
                    view.changeSummary(),
                    view.snapshot(),
                    view.createdAt(),
                    view.createdByName());
        }
    }
}
