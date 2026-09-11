package com.nexora.core.audit;

/**
 * 审计事件发布端口。
 *
 * <p>实施文档 §4.2 规定模块之间只允许通过 Public API / Facade、Domain Event、
 * Infrastructure Adapter 通信。本接口即 Nexora_Core 对外暴露的审计<strong>端口</strong>，
 * 由 Nexora_Audit（M05）模块提供实现（落库、检索、告警）。
 *
 * <p>在 M05 实现接入之前，平台使用 {@link LoggingAuditEventPublisher} 兜底，
 * 保证「任何核心路径都必须保留可检索日志」（AGENTS.md 日志与错误处理）。
 */
@FunctionalInterface
public interface AuditEventPublisher {

    /**
     * 发布一条审计事件。
     *
     * <p>实现方必须保证不抛异常影响主流程，且不得记录 Secrets 明文。
     *
     * @param event 审计事件
     */
    void publish(AuditEvent event);
}
