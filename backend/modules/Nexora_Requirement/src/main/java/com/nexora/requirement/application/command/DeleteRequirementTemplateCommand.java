package com.nexora.requirement.application.command;

/**
 * 删除需求模板的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §10.3。请求体只有一个字段：
 * {@code { "confirmed": true }}。
 *
 * <p><strong>为什么删除模板要二次确认</strong>（契约 §10.3）：① 它是<strong>物理删除</strong>
 * （仓储没有软删除），不可逆；② 模板是<strong>共享配置</strong>——删掉会影响所有用它的人。
 * 与之相对，删除评论<strong>不</strong>要确认（那是个人内容且是软删除）。
 *
 * <p>{@code confirmed} 用包装类型而不是 {@code boolean}：缺少字段与显式传
 * {@code false} 在 JSON 里是两种输入，用原始类型会把「没传」静默读成 {@code false}，
 * 于是「漏传确认」与「明确不确认」返回同一个 428——用户看不出自己少传了字段。
 *
 * @param confirmed 是否已二次确认
 */
public record DeleteRequirementTemplateCommand(Boolean confirmed) {
}
