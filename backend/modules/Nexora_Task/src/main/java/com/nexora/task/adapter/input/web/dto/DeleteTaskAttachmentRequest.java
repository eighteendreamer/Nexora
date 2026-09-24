package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.DeleteTaskAttachmentCommand;

/**
 * 删除任务附件请求（<strong>需二次确认</strong>）。
 *
 * <p>对应 {@code 04-api-contract.md} §7.2。
 *
 * <p><strong>为什么附件删除要二次确认而评论删除不要</strong>（契约 §7.2 与 §6.3）：
 * ① 附件是<strong>物理删除</strong>（评论是软删除，可由运维从库里恢复）；
 * ② 删掉元数据后外部对象键会失效，文件内容成为孤儿。
 * 二次确认把「我确定」变成一个显式的、可被审计的动作。
 *
 * <p><strong>为什么放在请求体而不是查询参数</strong>：契约 §1.8 把二次确认定义为
 * 请求体的 {@code confirmed} 字段（与 M07 的
 * {@code DeleteRequirementTemplateRequest} 同一手法）。放在查询参数会让
 * 「确认」出现在日志与浏览器历史里，而它不是一个可分享的状态。
 *
 * <p><strong>{@code confirmed} 用包装类型</strong>：缺少字段与显式传 {@code false}
 * 在 JSON 里是两种输入，用原始类型会把「没传」静默读成 {@code false}，
 * 于是「漏传确认」与「明确不确认」返回同一个 428。
 *
 * @param confirmed 是否已二次确认，必须为 {@code true}
 */
public record DeleteTaskAttachmentRequest(Boolean confirmed) {

    /**
     * 转成应用层命令。
     *
     * @return 删除命令
     */
    public DeleteTaskAttachmentCommand toCommand() {
        return new DeleteTaskAttachmentCommand(confirmed);
    }
}
