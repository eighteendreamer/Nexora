package com.nexora.log.domain.port;

import com.nexora.log.domain.model.LogStream;
import java.util.List;

/**
 * 日志推送端口（推 Loki）—— 由 {@code adapter/output/loki/LokiPushAdapter} 实现。
 *
 * <p>⚠️ <strong>失败抛异常</strong>（全部重试失败后）：调用方据此
 * <strong>不推进游标</strong>（at-least-once —— {@code 02} §4.4）。
 */
public interface LogIngestPort {

    /**
     * 推送一批流（**按 {@code (tenant, labels)} 分组后**）。
     *
     * @param tenantId 租户标识（= Loki 的 {@code X-Scope-OrgID}，只从服务端上下文取）
     * @param streams  流清单
     * @throws com.nexora.core.common.exception.NexoraException 推送失败（重试后仍失败）
     */
    void push(long tenantId, List<LogStream> streams);
}
