package com.nexora.log.domain.port;

import com.nexora.log.domain.model.LogRule;
import java.time.Instant;

/**
 * 规则「窗口内命中数」查询端口（评估用）—— 由 Loki 适配器实现。
 *
 * <p>⚠️ <strong>与检索不同的失败语义</strong>：评估轮的「查询失败」不是降级
 * （没有降级可言——不知道命中数就不能推进状态），而是
 * {@link EvaluationQueryException}：评估服务对<strong>单条规则</strong>记 WARN + 跳过本轮，
 * <strong>不连坐整轮</strong>。
 */
public interface RuleHitCountPort {

    /**
     * 查某规则在窗口内的命中数。
     *
     * @param tenantId 租户标识
     * @param rule     规则
     * @param now      参照时刻
     * @return 命中数
     * @throws EvaluationQueryException Loki 不可达 / 表达式被拒（如 RE2 不兼容）
     */
    long countHits(long tenantId, LogRule rule, Instant now);

    /** 评估查询失败（可预期的失败 —— 由评估服务捕获并记 WARN）。 */
    class EvaluationQueryException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /**
         * 构造。
         *
         * @param message 说明
         * @param cause   根因
         */
        public EvaluationQueryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
