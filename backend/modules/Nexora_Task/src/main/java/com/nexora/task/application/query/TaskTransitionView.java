package com.nexora.task.application.query;

import java.time.Instant;
import java.util.List;

/**
 * 状态流转响应读模型（7 个流转端点共用）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.2。<strong>必须返回 {@code allowedActions}</strong>
 * （00-scope §四第 5 条）：流转成功后状态变了，旧页面上的按钮集合已失效。
 * 若前端要自己重算，它就得维护一份状态机副本——那正是要避免的。
 *
 * <p><strong>也返回 {@code version}</strong>：前端拿着新版本号，
 * 可以立刻发起下一个操作，无需重载详情。
 *
 * @param id             任务标识
 * @param status         流转后的状态
 * @param version        流转后的乐观锁版本
 * @param completedAt    完成时间，可为 {@code null}
 * @param cancelledAt    取消时间，可为 {@code null}
 * @param reopenedAt     重新打开时间，可为 {@code null}
 * @param verifiedAt     确认修复时间，可为 {@code null}
 * @param allowedActions 流转后允许的动作清单
 */
public record TaskTransitionView(
        long id,
        String status,
        long version,
        Instant completedAt,
        Instant cancelledAt,
        Instant reopenedAt,
        Instant verifiedAt,
        List<String> allowedActions) {
}
