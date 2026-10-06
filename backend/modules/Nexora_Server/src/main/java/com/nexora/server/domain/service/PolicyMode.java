package com.nexora.server.domain.service;

/**
 * 危险命令的处置模式（{@code 01-module-design.md} D4）。
 *
 * <h2>⚠️ 三个值，不是两个</h2>
 * <p>「拦截」与「放行」之间还有一档：<strong>让用户确认</strong>。
 * 把它压成布尔会让「<em>是否可被用户覆盖</em>」这个区别消失 ——
 * 而 {@code rm -rf /} 与 {@code docker system prune} 需要的正是不同的处置。
 *
 * <h2>⚠️ 内置策略里<u>没有</u> {@code DENY}</h2>
 * <p>{@code 09-test-plan.md} §2.1 逐条枚举了 18 个用例，
 * <strong>九条危险命令的期望值全部是 {@code CONFIRM}</strong>，
 * 非危险命令是 {@code ALLOW}。
 *
 * <p>{@code DENY} 仍然存在，是因为 {@code 00-scope.md} §2.3 允许
 * <strong>平台 / Agent 下发一份「只收紧不放宽」的策略</strong> ——
 * 收紧后的规则可以是 {@code DENY}。
 * 也就是说：<strong>{@code DENY} 是「被收紧后」的取值，不是内置默认值。</strong>
 */
public enum PolicyMode {

    /**
     * 直接拒绝（HTTP 403）。
     *
     * <p>⚠️ <strong>用户无法覆盖它</strong>（确认参数对它无效）——
     * 这是它与 {@link #CONFIRM} 的唯一区别，也是它存在的理由。
     */
    DENY,

    /**
     * 需要二次确认（HTTP 428）。
     *
     * <p>请求带 {@code confirmed = true} 时放行。
     */
    CONFIRM,

    /**
     * 放行。
     */
    ALLOW
}
