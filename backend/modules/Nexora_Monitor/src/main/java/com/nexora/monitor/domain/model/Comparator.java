package com.nexora.monitor.domain.model;

/**
 * 阈值比较符（{@code 02-domain-model.md} §六）。
 *
 * <h2>⚠️ 刻意<u>只有两个</u></h2>
 * <p>阈值型告警只有「高于阈值」与「低于阈值」两种有意义。
 * ⚠️ {@code !=} / {@code ==} 对连续指标是<strong>配错了</strong> ——
 * 「CPU 恰好等于 90.00%」几乎永不成立（{@code 02} §4.2 第 2 条）。
 *
 * <p>⚠️ <strong>判据：封闭集越小，值班的人要分辨的情况越少</strong> ——
 * 每多一个取值就多一次判断分歧。
 */
public enum Comparator {

    /** 大于阈值（例如「CPU 使用率 &gt; 90」）。 */
    GT,

    /** 小于阈值（例如「可用内存 &lt; 100000 KB」）。 */
    LT;

    /**
     * 判定实际值是否<strong>满足</strong>本比较。
     *
     * @param actual    实际值
     * @param threshold 阈值
     * @return 满足返回 {@code true}
     */
    public boolean test(double actual, double threshold) {
        return this == GT ? actual > threshold : actual < threshold;
    }
}
