package com.nexora.tenant.application.command;

/**
 * 变更租户状态命令。
 *
 * <p>高危操作：{@code confirmed} 必须为 true，否则拒绝（实施文档 §58 二次确认）。
 *
 * @param action    目标动作
 * @param reason    原因，写入审计
 * @param confirmed 是否已二次确认
 */
public record ChangeTenantStatusCommand(TenantStatusAction action, String reason, boolean confirmed) {

    /** 状态变更动作。 */
    public enum TenantStatusAction {
        /** 启用。 */
        ENABLE,
        /** 禁用。 */
        DISABLE,
        /** 归档（终态）。 */
        ARCHIVE
    }
}
