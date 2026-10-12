package com.nexora.log.domain.model;

/**
 * 检索方向（{@code 04-api-contract.md} §3.1）。
 *
 * <table border="1">
 *   <caption>两个方向</caption>
 *   <tr><th>方向</th><th>语义</th><th>场景</th></tr>
 *   <tr><td>{@code BACKWARD}</td><td>由新到旧</td>
 *       <td>浏览（默认）：首屏拿最新，翻页用 {@code nextFrom} 作下一轮的 {@code to}</td></tr>
 *   <tr><td>{@code FORWARD}</td><td>由旧到新</td>
 *       <td><strong>实时跟随</strong>：前端定时器用 {@code from = 上一批最后一行的时间戳} 轮询
 *           （⚠️ 平台<strong>不引入 SSE</strong> —— 无先例）</td></tr>
 * </table>
 */
public enum SearchDirection {

    /** 由新到旧（浏览）。 */
    BACKWARD,

    /** 由旧到新（跟随）。 */
    FORWARD
}
