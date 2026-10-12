package com.nexora.monitor.domain.model;

import java.math.BigDecimal;

/**
 * 一次指标<strong>读数</strong>（{@code 02-domain-model.md} §六 / §6.1）。
 *
 * <h2>⚠️⚠️ 它是「未知 ≠ 否」在本模块的<u>单点</u>落点</h2>
 * <p>{@code value == null} <strong>不是 0</strong>，而是「<strong>这个窗口里没有任何可用的值</strong>」。
 * 两种情况都会得到 {@code null}（{@code 03-database-design} §3.4）：
 * <ol>
 *   <li>窗口内样本<strong>全是 NULL</strong>（采不到）；</li>
 *   <li>窗口内<strong>一个样本都没有</strong>（心跳没跑）。</li>
 * </ol>
 * 而「样本都是 0」（<strong>真的空闲</strong>）会得到 {@code 0} ——
 * ⚠️ <strong>把前者渲染成 0 会让「一台死掉的机器看起来 CPU 空闲」</strong>。
 *
 * <h2>⚠️ 与 {@link MetricBucket} 的分工（<u>不是</u>重复）</h2>
 * <ul>
 *   <li>{@link MetricBucket} —— <strong>三个统计量 + 样本数</strong>，
 *       三者必须<strong>一起看</strong>（有双向不变式）；</li>
 *   <li>{@code MetricValue} —— <strong>单点读数</strong>，
 *       用于「总览 / 最新样本 / 告警求值的输入」。</li>
 * </ul>
 *
 * <p>⚠️ <strong>它是领域内部类型，不进 JSON</strong> ——
 * 对外（{@code 04} §3.2）的 {@code metrics} 里直接是裸数字或 {@code null}，
 * 因此<strong>不需要</strong> {@code @JsonValue}（{@code MEMORY.md} 5.6 的判据只对
 * 「对外暴露的单值包装类型」成立）。
 *
 * @param value 读数，可为 {@code null}（表示<strong>未知</strong>）
 */
public record MetricValue(BigDecimal value) {

    /** 「未知」的共享实例（{@code value} 为 {@code null}）。 */
    private static final MetricValue UNKNOWN = new MetricValue(null);

    /**
     * 一个「未知」的读数。
     *
     * <p>⚠️ 用它而不是 {@code null} —— 让「未知」在代码里<strong>看得见</strong>，
     * 而不是靠调用方记得判空。
     *
     * @return 未知读数
     */
    public static MetricValue unknown() {
        return UNKNOWN;
    }

    /**
     * 一个已知的读数。
     *
     * @param value 数值
     * @return 读数
     * @throws IllegalArgumentException 传入 {@code null}（要「未知」请用 {@link #unknown()}）
     */
    public static MetricValue of(BigDecimal value) {
        if (value == null) {
            throw new IllegalArgumentException("已知读数不可为 null —— 未知请用 MetricValue.unknown()");
        }
        return new MetricValue(value);
    }

    /**
     * 是否为「未知」。
     *
     * @return {@code value} 为 {@code null} 时返回 {@code true}
     */
    public boolean isUnknown() {
        return value == null;
    }

    /**
     * 取数值用于比较。
     *
     * <p>⚠️ 它是 {@link Comparator#test(double, double)} 的桥 ——
     * 因此<strong>未知时直接抛</strong>，逼调用方<strong>先</strong>判
     * {@link #isUnknown()}（{@code AlertRuleEvaluator} 就是这么用的：
     * 「值未知」<strong>不</strong>能当成「不满足」，也<strong>不</strong>能当成「满足」——
     * 它只能<strong>不推进状态机</strong>）。
     *
     * @return 数值
     * @throws IllegalStateException 读数为未知
     */
    public double requireKnown() {
        if (value == null) {
            throw new IllegalStateException("读数未知，调用方必须先判 isUnknown()");
        }
        return value.doubleValue();
    }
}
