package com.nexora.core.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 审计事件的日志兜底实现。
 *
 * <p>在 Nexora_Audit（M05）提供落库实现之前，平台通过本实现保证审计信息
 * 至少进入可检索日志，避免审计链路出现空档。
 *
 * <p>使用独立 logger 名称 {@code NEXORA_AUDIT}，便于日志采集侧单独分流。
 */
public class LoggingAuditEventPublisher implements AuditEventPublisher {

    private static final Logger log = LoggerFactory.getLogger("NEXORA_AUDIT");

    @Override
    public void publish(AuditEvent event) {
        if (event == null) {
            return;
        }
        log.info(
                "audit action={} resourceType={} resourceId={} tenantId={} operatorId={}"
                        + " success={} highRisk={} detail={}",
                event.action(),
                event.resourceType(),
                event.resourceId(),
                event.tenantId(),
                event.operatorId(),
                event.success(),
                event.highRisk(),
                event.detail());
    }
}
