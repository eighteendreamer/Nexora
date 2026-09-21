package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.DeleteRequirementTemplateCommand;

/**
 * 删除需求模板请求（<strong>需二次确认</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §10.3。
 *
 * <p><strong>为什么删除模板要二次确认而删除评论不要</strong>（契约 §10.3）：
 * ① 删除模板<strong>不可逆</strong>（没有软删除，库层是物理删除）；
 * ② 模板是<strong>共享配置</strong>——删掉会影响所有用它的人，而评论是个人内容。
 * 二次确认把「我确定」变成一个<strong>显式的、可被审计的</strong>动作。
 *
 * <p><strong>{@code confirmed} 用包装类型</strong>：缺少字段与显式传 {@code false}
 * 在 JSON 里是两种输入。用原始类型会把「没传」静默读成 {@code false}，
 * 于是「漏传确认」与「明确不确认」返回同一个 428——两者的用户意图完全不同。
 *
 * @param confirmed 是否已二次确认，必须为 {@code true}
 */
public record DeleteRequirementTemplateRequest(Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 删除命令
     */
    public DeleteRequirementTemplateCommand toCommand() {
        return new DeleteRequirementTemplateCommand(confirmed);
    }
}
