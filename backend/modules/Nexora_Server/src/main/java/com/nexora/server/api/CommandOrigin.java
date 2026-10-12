package com.nexora.server.api;

/**
 * 命令的触发来源（<strong>M13 Log 采集引入</strong> —— {@code Nexora_Log/01-module-design.md} D101）。
 *
 * <h2>⚠️⚠️ 它只说「<u>谁</u>触发的」；「留痕级别」由 M10 决定</h2>
 * <p>调用方<strong>不能</strong>用它来选择「记什么、不记什么」——
 * 那会把留痕策略<strong>下放给每一个调用方</strong>，而策略一旦分散就<strong>必然分叉</strong>
 * （AGENTS.md 硬约束 ②）。本枚举只回答一个问题：
 * <strong>这是「用户动作」，还是「平台的定时任务」？</strong>
 * 具体的分级（{@code SCHEDULER} 不写审计、仍写命令日志与事件）在
 * {@link ServerExecutionFacade} 的 7 参 {@code execute} 一处实现。
 *
 * <h2>⚠️ 为什么需要第二级（历史）</h2>
 * <p>M13 之前只有一条执行路径（用户动作）→ 每次都写「命令日志 + 事件 + <strong>审计</strong>」。
 * 而 M13 的日志采集是<strong>定时</strong>的（每源每分钟级）——
 * 按 M12 的既有教条「<strong>定时任务不写审计</strong>（高频、无用户动作）」，
 * 每轮采集写一条审计会把 M05 的审计表<strong>淹成噪声</strong>
 * （审计回答的是「<strong>谁</strong>做了什么」，不是「系统又跑了一轮」）。
 *
 * <p>⚠️ M10 自己<strong>已有同样的先例</strong>：{@code collectMetrics}（心跳采指标）
 * <strong>直接调 transport、不走 {@code runAndRecord}</strong> ——
 * 「内部 / 定时」与「用户发起」<strong>本来就有两个留痕等级</strong>，
 * 本枚举只是把它<strong>显式化</strong>（而不是让 M13 自己去判断「够不够审计」——那是两份策略）。
 *
 * <h2>⚠️ 一处刻意<u>不</u>分级的路径：命令被拒绝（DENY）</h2>
 * <p>{@code SCHEDULER} 的命令若命中危险规则，<strong>仍然写审计</strong>（{@code server.command.denied}）——
 * 因为「被拒绝的命令」是<strong>安全事件</strong>（低频、高价值），
 * 而分级只对<strong>成功的例行执行</strong>生效。详见
 * {@code ServerConnectionService#denyAndThrow} 的 javadoc。
 */
public enum CommandOrigin {

    /**
     * 用户动作（界面点击 / 直接调端点）。
     *
     * <p>⚠️ <strong>默认值</strong> —— 6 参版 {@code execute} 即此（M11 的既有调用零改动）。
     */
    USER,

    /**
     * 平台的定时任务（v1 唯一消费者：<strong>M13 的日志采集</strong>）。
     *
     * <p>留痕级别：<strong>不写审计</strong>；仍写命令日志（可查、可轮转）与
     * {@code ServerCommandExecutedEvent}（订阅方需要它）。
     */
    SCHEDULER
}
