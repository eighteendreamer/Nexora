package com.nexora.cicd.application;

import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import org.springframework.scheduling.support.CronExpression;

/**
 * cron **全量语法**校验（应用层——{@code CronExpression} 值对象只管形状）。
 *
 * <h2>⚠️ 为什么分成两层（不是两份实现）</h2>
 * <ul>
 *   <li><strong>domain 的 {@code CronExpression}</strong>：形状 —— 5 段 + 数字字符集
 *       （domain 不引 Spring 容器——架构规则）；</li>
 *   <li><strong>本类</strong>：语法 —— 交给平台的求值器（{@code spring-context} 的
 *       {@code CronExpression}，**唯一实现**）——范围 / 步长 / 列表的语义错误在这里报。</li>
 * </ul>
 * <p>⚠️ 求值器**只收 6 段**（实测：「must consist of 6 fields」）——平台格式是 5 段，
 * 转换的唯一处是 {@code CronExpression.sixFieldForm()}（前补秒位 0）。
 *
 * <p>⚠️ 保存时校验**不是为了拦住什么危险**，而是 fail-closed：不校验的话，一条写错的
 * cron 会静默地「永远不触发」（{@code 02} §3.3 不变式 4 的同族判据）。
 */
public final class CronGrammar {

    private CronGrammar() {
    }

    /**
     * 校验 5 段式 cron 的完整语法。
     *
     * @param fiveField 5 段表达式（形状已由 {@code CronExpression} 保证）
     * @throws NexoraException 语法不合法（{@code CI_DEFINITION_INVALID}——message 带求值器的原话）
     */
    public static void requireValid(String fiveField) {
        try {
            CronExpression.parse("0 " + fiveField);
        } catch (IllegalArgumentException error) {
            throw new NexoraException(
                    CiErrorCode.CI_DEFINITION_INVALID, "定时表达式不合法：" + error.getMessage());
        }
    }
}
