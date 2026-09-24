package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.DeleteTaskWorkLogCommand;

/**
 * 删除工时请求（<strong>需二次确认</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §9.3。
 *
 * <p><strong>为什么删工时是高危</strong>（契约 §9.3）：工时是 M13 报表的输入，
 * 删掉会让报表的数字变小<strong>且不可追溯</strong>——报表不会显示「这里少了一条」。
 * 因此 {@code confirmed} 必须显式为 {@code true}。
 *
 * <p><strong>为什么放在请求体而不是查询参数</strong>：契约 §1.8 把二次确认定义为
 * 请求体的 {@code confirmed} 字段（与 M07 的
 * {@code DeleteRequirementTemplateRequest} 同一手法）。
 *
 * @param confirmed 是否已二次确认，必须为 {@code true}
 */
public record DeleteTaskWorkLogRequest(Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 删除命令
     */
    public DeleteTaskWorkLogCommand toCommand() {
        return new DeleteTaskWorkLogCommand(confirmed);
    }
}
