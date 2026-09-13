package com.nexora.organization.application.command;

/**
 * 变更企业状态命令。
 *
 * <p>高危操作：{@code confirmed} 必须为 true，否则拒绝（实施文档 §58 二次确认）。
 *
 * @param action    目标动作
 * @param reason    原因，写入审计
 * @param confirmed 是否已二次确认
 */
public record ChangeOrganizationStatusCommand(
        OrganizationStatusAction action, String reason, boolean confirmed) {

    /** 状态变更动作。 */
    public enum OrganizationStatusAction {
        /** 启用。 */
        ENABLE,
        /** 停用。 */
        DISABLE
    }
}
