package com.nexora.log.domain.port;

import com.nexora.log.domain.model.LogPage;
import com.nexora.log.domain.model.LogQuery;

/**
 * 日志检索端口（查 Loki）—— 由 {@code adapter/output/loki/LokiSearchAdapter} 实现。
 *
 * <p>⚠️ <strong>Loki 不可达不抛异常</strong>：返回
 * {@link SearchOutcome#degraded()} 的空页 —— 「日志存储挂了」是世界的状态，
 * 照 {@code 04} §3.1 用 {@code 200 + degradations} 表达。
 */
public interface LogSearchPort {

    /**
     * 检索。
     *
     * @param tenantId 租户标识（= Loki 的 {@code X-Scope-OrgID}）
     * @param query    参数（已夹紧）
     * @return 结果（含降级标记）
     */
    SearchOutcome search(long tenantId, LogQuery query);

    /**
     * 检索结果 + 降级标记。
     *
     * @param page     页
     * @param degraded 存储是否不可达（不可达时 {@code page} 为空页）
     */
    record SearchOutcome(LogPage page, boolean degraded) {
    }
}
