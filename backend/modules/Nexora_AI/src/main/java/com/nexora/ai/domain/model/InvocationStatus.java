package com.nexora.ai.domain.model;

/**
 * 调用状态（{@code 02} §3.1 —— <b>2 态，而且<b>没有状态机</b></b>）。
 *
 * <h2>⚠️⚠️ 为什么没有 {@code PENDING}</h2>
 * <p>本模块的调用是<b>同步</b>的：请求线程一直等到模型返回（或超时）。
 * 于是「先写一条 PENDING、拿到结果再改成 SUCCEEDED」只有一种效果 ——
 * 把 `ai_invocation` 变成<b>可变表</b>，而它存在的意义恰恰是<b>不可变的事实记录</b>
 * （{@code 02} §4.2 的 append-only，`MEMORY.md` 1.8④ 形状保证）。
 *
 * <p>⚠️ 代价（如实写）：进程在调用中途被杀 → **不会留下任何记录**。
 * 这是有意的取舍：留一条永远 PENDING 的僵尸行，会让「今日调用数」与「实际花掉的钱」
 * 从此对不上，而它对排查的帮助远小于它对账目的破坏。
 *
 * <h2>⚠️ 所以本枚举没有 {@code requireTransitionTo}</h2>
 * <p>两个值都是终态。给它配一套转移表只会让人以为「有地方会改它」。
 * → 状态机只用在真正有演进的地方：{@link ProposalStatus}。
 */
public enum InvocationStatus {

    /** 成功（⚠️ {@code errorCode} 必为空）。 */
    SUCCEEDED,

    /** 失败（⚠️ {@code errorCode} 必非空）。 */
    FAILED
}
