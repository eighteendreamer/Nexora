package com.nexora.testcase.application.query;

/**
 * 移动套件的结果（读模型）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.4 的移动端点响应。
 *
 * <p><strong>为什么要返回 {@code affectedCount}</strong>：
 * 移动套件是<strong>一次业务操作、N 行副作用</strong>（被移动节点的全部后代
 * 都改了 {@code path} 与 {@code depth}）。把它返回给调用方，
 * 让「这次移动影响面多大」成为<strong>可见的事实</strong>——
 * 否则用户点完移动后，界面上没有任何东西能证明「子树真的跟着走了」。
 *
 * @param testSuiteId      被移动的套件标识
 * @param previousParentId 移动前的父套件，可为 {@code null}（原本是根套件）
 * @param newParentId      移动后的父套件，可为 {@code null}（提升为根套件）
 * @param affectedCount    受影响的后代行数（**不含被移动节点自己**）
 */
public record MoveSuiteView(
        long testSuiteId,
        Long previousParentId,
        Long newParentId,
        int affectedCount) {
}
