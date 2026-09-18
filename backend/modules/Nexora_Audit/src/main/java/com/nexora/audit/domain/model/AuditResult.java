package com.nexora.audit.domain.model;

/**
 * 审计结果（三态而非布尔）。
 *
 * <p><strong>为什么不是 {@code boolean}</strong>：{@code AuditEvent.success} 恒为 {@code true}
 * （{@code CommandSupport.audit} 硬编码），而「被拒绝」与「执行失败」是完全不同的安全信号——
 * 前者是「有人在敲门」，后者是「门锁坏了」。合并成 false 会让这两类无法区分。
 *
 * <p>{@link #DENIED} 只从领域事件订阅来（{@code PermissionDeniedEvent}），
 * 不从审计端口来：拒绝发生在拦截器 / 校验层，那里没有命令服务、拿不到
 * {@code AuditEventPublisher}（{@code 01-module-design.md} §4.4）。
 */
public enum AuditResult {

    /** 动作执行成功。 */
    SUCCEEDED,

    /** 动作执行失败（业务异常）。 */
    FAILED,

    /** 动作被拒绝（权限不足；高危操作未二次确认第一阶段不产生此值）。 */
    DENIED
}
