package com.nexora.resource.domain.model;

/**
 * 一条进程（{@code 04-api-contract} §3.7）。
 *
 * <h2>⚠️⚠️ 它是<u>观测记录</u>，不是聚合 —— 因此不落库</h2>
 * <p>{@code 00-scope} D6：进程<strong>不进资源表</strong>，三条理由：
 * <ol>
 *   <li><strong>pid 会复用</strong> —— 存下来的 pid 下一分钟可能指向另一个进程，
 *       而「这个 pid 曾经是谁」没有查询价值；</li>
 *   <li>输出可达数百 KB；</li>
 *   <li>它<strong>不参与 {@code ResourceResolvePolicy}</strong>（建议只看容器与 Compose 项目）。</li>
 * </ol>
 * <p>因此它只在「进程」页<strong>按需拉取</strong>，是一个<strong>即时快照</strong>。
 *
 * <h2>⚠️⚠️ {@code cpuPct} / {@code memPct} 可为 {@code null}</h2>
 * <p>与 {@code 01-module-design} D2「<strong>采不到 ≠ 0</strong>」同源：
 * {@code ps} 的某一列缺失或格式不认识时，对应字段是 {@code null}，<strong>不是 0</strong>。
 * <p>理由：{@code 0%} 与「不知道」在界面上是两件事 ——
 * 前者是「这个进程没吃 CPU」，后者是「我们没读到」。
 *
 * <p>⚠️ <strong>本类型不做校验</strong>：它是观测记录，不是值对象 ——
 * 进程名可以含空格、用户可以是数字 uid、命令行可以任意长。
 * 给它加白名单会把「被管机器上真实存在的进程」判成非法。
 *
 * @param pid     进程号
 * @param user    用户（**可能是数字 uid** —— 用户名查不到时 {@code ps} 就给数字）
 * @param command 命令行（{@code ps} 的 {@code args} 列，**含参数，可含空格**）
 * @param cpuPct  CPU 占用百分比；**读不到时为 {@code null}**
 * @param memPct  内存占用百分比；**读不到时为 {@code null}**
 */
public record ProcessEntry(long pid, String user, String command, Double cpuPct, Double memPct) {

    /**
     * 构造并归一化。
     *
     * <p>⚠️ {@code user} / {@code command} 为 {@code null} 时归一成空串 ——
     * 它们只用于展示，而 {@code null} 会让前端多写一处判空。
     *
     * @param pid     进程号
     * @param user    用户
     * @param command 命令行
     * @param cpuPct  CPU 占用
     * @param memPct  内存占用
     */
    public ProcessEntry {
        user = user == null ? "" : user;
        command = command == null ? "" : command;
    }
}
