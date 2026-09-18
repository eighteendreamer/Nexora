package com.nexora.audit.api;

import java.time.Instant;
import java.util.List;

/**
 * 审计查询对外接口。
 *
 * <p>供其它模块查询审计（例如「这个项目最近被谁改过」）。
 * 窗口校验在 {@link AuditQueryWindow} 的构造器里完成，因此**不存在
 * 「调用方忘了校验」的可能**——非法窗口在构造时就被拒绝。
 */
public interface AuditQueryFacade {

    /**
     * 按窗口查询审计记录。
     *
     * @param window 查询窗口（含租户标识）
     * @return 审计快照列表
     */
    List<AuditLogSnapshot> query(AuditQueryWindow window);

    /**
     * 按窗口计数。
     *
     * @param window 查询窗口
     * @return 条数
     */
    long count(AuditQueryWindow window);

    /**
     * 高危操作计数（供监控与告警）。
     *
     * @param tenantId 租户标识
     * @param from     起始时间
     * @param to       结束时间
     * @return 条数
     */
    long countHighRisk(long tenantId, Instant from, Instant to);
}
