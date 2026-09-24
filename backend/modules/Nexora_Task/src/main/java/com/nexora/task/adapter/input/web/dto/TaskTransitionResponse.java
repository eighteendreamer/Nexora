package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskTransitionView;
import java.time.Instant;
import java.util.List;

/**
 * 状态流转响应（<strong>含 {@code allowedActions}</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2。
 *
 * <p><strong>流转接口必须返回 {@code allowedActions}</strong>：流转成功后状态变了，
 * <strong>旧页面上的按钮集合已失效</strong>。若前端要自己重算，它就得维护一份状态机
 * 副本——那正是要避免的（{@code 00-scope} §四第 5 条）。
 *
 * <p><strong>也返回 {@code version}</strong>：前端拿着新版本号可以立刻发起下一个操作，
 * 无需重载详情。
 *
 * <p><strong>为什么不是完整详情</strong>：流转只改状态与四个时间戳，
 * 返回完整详情会让每次点按钮都多读一遍标签、关联需求与计数（详情要 6 次跨表查询）。
 * 前端在流转后若要完整详情会自行刷新——这是刻意的取舍。
 *
 * @param id             任务标识
 * @param status         流转后的状态
 * @param version        流转后的乐观锁版本
 * @param completedAt    完成时间，可为 {@code null}
 * @param cancelledAt    取消时间，可为 {@code null}
 * @param reopenedAt     重开时间，可为 {@code null}
 * @param verifiedAt     确认时间，可为 {@code null}
 * @param allowedActions 流转后的允许动作清单（后端算出，前端只渲染）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskTransitionResponse(
        long id,
        String status,
        long version,
        Instant completedAt,
        Instant cancelledAt,
        Instant reopenedAt,
        Instant verifiedAt,
        List<String> allowedActions) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskTransitionResponse from(TaskTransitionView view) {
        return new TaskTransitionResponse(
                view.id(),
                view.status(),
                view.version(),
                view.completedAt(),
                view.cancelledAt(),
                view.reopenedAt(),
                view.verifiedAt(),
                view.allowedActions());
    }
}
