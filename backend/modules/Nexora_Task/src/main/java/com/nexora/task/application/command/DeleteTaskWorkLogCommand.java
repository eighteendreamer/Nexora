package com.nexora.task.application.command;

/**
 * 删除工时命令（<strong>高危，需二次确认</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.3。工时是 M13 报表的输入，
 * 删掉会让报表的数字变小且<strong>不可追溯</strong>（与只追加的变更记录相反，
 * 工时是物理删除），因此必须显式确认。
 *
 * @param confirmed 二次确认标记；不为 {@code true} 时返回 428
 */
public record DeleteTaskWorkLogCommand(Boolean confirmed) {
}
