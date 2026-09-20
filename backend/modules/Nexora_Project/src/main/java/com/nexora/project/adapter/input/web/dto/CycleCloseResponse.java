package com.nexora.project.adapter.input.web.dto;

/**
 * 关闭迭代的响应。
 *
 * <p>对应 {@code 04-api-contract.md} §4 的 {@code close} 接口。
 *
 * <p><strong>{@code unfinishedHint} 是纯文本提示，不是数据</strong>：M06 不知道
 * 该迭代下有多少未完成项（那在 M08，且依赖方向禁止）。给一个「可能仍有」的提示，
 * 是为了让用户知道<strong>我们没有搬运任务</strong>，而不是让他以为
 * 「关了就自动搬好了」。
 *
 * @param id             迭代标识
 * @param status         关闭后的状态（恒为 {@code COMPLETED}）
 * @param unfinishedHint 未完成项提示文案
 */
public record CycleCloseResponse(Long id, String status, String unfinishedHint) {
}
