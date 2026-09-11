package com.nexora.core.audit;

import com.nexora.core.tenant.TenantContext;
import java.time.Instant;

/**
 * 审计事件。
 *
 * <p>对应实施文档 §15「审计」：登录日志、操作日志、权限拒绝、API 调用、高危操作、
 * SSH 命令、部署操作、文件操作、数据库查询均以统一事件形态进入审计链路。
 *
 * <p>本记录只承载数据，落库与检索由 Nexora_Audit（M05）模块负责。
 *
 * <p>注意（实施文档 §57）：{@link #detail()} 禁止写入 Secrets 明文。
 *
 * @param action       操作标识，如 {@code server.restart}
 * @param resourceType 资源类型，如 {@code server}
 * @param resourceId   资源标识
 * @param tenantId     租户标识
 * @param operatorId   操作人标识
 * @param success      是否成功
 * @param highRisk     是否高危操作（高危操作需二次确认并留痕）
 * @param detail       补充说明，禁止包含敏感信息
 * @param occurredAt   发生时间
 */
public record AuditEvent(
        String action,
        String resourceType,
        String resourceId,
        String tenantId,
        String operatorId,
        boolean success,
        boolean highRisk,
        String detail,
        Instant occurredAt) {

    /**
     * 构造一条普通审计事件，自动带上当前租户上下文与时间戳。
     *
     * @param action       操作标识
     * @param resourceType 资源类型
     * @param resourceId   资源标识
     * @param success      是否成功
     * @param detail       补充说明
     * @return 审计事件
     */
    public static AuditEvent of(
            String action, String resourceType, String resourceId, boolean success, String detail) {
        return new AuditEvent(
                action,
                resourceType,
                resourceId,
                TenantContext.get(),
                null,
                success,
                false,
                detail,
                Instant.now());
    }
}
