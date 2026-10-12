package com.nexora.monitor.domain.model;

/**
 * 一次<strong>条件判定</strong>的结果（{@code 02-domain-model.md} §6.1）。
 *
 * <h2>⚠️⚠️ 它是<u>三</u>态，不是「是 / 否」</h2>
 * <p>「值未知」<strong>既不</strong>等于「满足」，<strong>也不</strong>等于「不满足」：
 * <ul>
 *   <li>当成「不满足」→ 一次采不到会让<strong>正在响的告警被误判为已恢复</strong>
 *       （而「恢复通知」会发出去 —— 运维会以为问题解决了）；</li>
 *   <li>当成「满足」→ 一次采不到会让<strong>去抖计数 +1</strong> →
 *       凑够阈值就<strong>误报</strong>。</li>
 * </ul>
 * 正确处置是<strong>不推进状态机</strong>（{@code AlertRuleEvaluator} 的落点）。
 *
 * <p>⚠️ 与 M10 的「采不到写 NULL」、M12 的「窗口无样本是 null 不是 0」<strong>同一条判据</strong>
 * （「未知 ≠ 否」）—— 只是它出现在<strong>判定</strong>这一层。
 */
public enum ConditionOutcome {

    /** 满足规则条件（例如「CPU 使用率 &gt; 90」成立）。 */
    SATISFIED,

    /** 不满足规则条件。 */
    NOT_SATISFIED,

    /**
     * <strong>判不了</strong> —— 该窗口内没有任何可用的值
     * （样本全是 {@code null}，或一个样本都没有）。
     *
     * <p>⚠️ 它<strong>不</strong>推进状态机。
     */
    UNKNOWN
}
