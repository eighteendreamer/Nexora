package com.nexora.deployment.adapter.input.web.dto;

import com.nexora.deployment.application.StepView;
import java.time.Instant;
import java.util.List;

/**
 * 部署历史响应（{@code 04} §3.4 —— `{ "steps": [...] }` 的信封）。
 *
 * <p>⚠️ 外层包一个对象而不是直接返回数组：数组形态在「将来加字段
 * （比如 `truncatedCount`）」时会变成破坏性变更。
 *
 * @param steps 时间线（按 `id` 升序）
 */
public record StepsResponse(List<Step> steps) {

    /**
     * 由视图列表转换。
     *
     * @param views 视图列表
     * @return 响应
     */
    public static StepsResponse from(List<StepView> views) {
        return new StepsResponse(views.stream().map(Step::from).toList());
    }

    /**
     * 一条阶段记录。
     *
     * <p>⚠️ `SKIPPED` 的 `exitCode` / `output` 都是 {@code null}
     * （不是 0 / 空串 ——「没跑」与「跑了但没输出」必须能区分）。
     *
     * @param id         标识
     * @param stage      阶段
     * @param status     结果
     * @param exitCode   退出码（`SKIPPED` 为 {@code null}）
     * @param output     输出（`SKIPPED` 为 {@code null}；已截断）
     * @param truncated  输出是否被截断
     * @param startedAt  开始
     * @param finishedAt 结束
     */
    public record Step(
            long id,
            String stage,
            String status,
            Integer exitCode,
            String output,
            boolean truncated,
            Instant startedAt,
            Instant finishedAt) {

        /**
         * 由视图转换。
         *
         * @param view 视图
         * @return 记录
         */
        public static Step from(StepView view) {
            return new Step(
                    view.id(),
                    view.stage(),
                    view.status(),
                    view.exitCode(),
                    view.output(),
                    view.truncated(),
                    view.startedAt(),
                    view.finishedAt());
        }
    }
}
