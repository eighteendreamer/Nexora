package com.nexora.monitor.domain.model;

import java.math.BigDecimal;

/**
 * 一个聚合桶（{@code 02-domain-model.md} §六 / {@code 03-database-design.md} §三）。
 *
 * <h2>⚠️⚠️ 三个值可空 —— 「窗口内没有样本」不是 0</h2>
 * <table border="1">
 *   <caption>三种情况必须分得开</caption>
 *   <tr><th>情况</th><th>{@code sampleCount}</th><th>{@code avg}/{@code min}/{@code max}</th></tr>
 *   <tr><td>窗口内样本<strong>全是 null</strong>（采不到）</td><td>&gt; 0</td><td><strong>全 null</strong></td></tr>
 *   <tr><td>窗口内<strong>一个样本都没有</strong>（心跳没跑）</td><td><strong>0</strong></td><td><strong>全 null</strong></td></tr>
 *   <tr><td>窗口内样本都是 0（<strong>真的空闲</strong>）</td><td>&gt; 0</td><td><strong>0</strong></td></tr>
 * </table>
 *
 * <p>⚠️ <strong>前两行都是「没有数据」，但 {@code sampleCount} 不同</strong> ——
 * 因此<strong>不能用 {@code sampleCount == 0} 代替「值是 null」来判断「有没有数据」</strong>：
 * 两个判据都要（{@code sampleCount} 答「采了几次」，{@code avg} 答「值是多少」）。
 *
 * <p>⚠️⚠️ <strong>把 null 渲染成 0 会让「一台死掉的机器看起来 CPU 空闲」</strong> ——
 * 这是本模块<strong>唯一</strong>会误导运维判断的错误。
 *
 * @param bucketStart 桶起点（epoch 秒，已按档位对齐）
 * @param avg         均值，可为 {@code null}
 * @param min         最小值，可为 {@code null}
 * @param max         最大值，可为 {@code null}
 * @param sampleCount 参与聚合的样本数（**≥ 0**）
 */
public record MetricBucket(
        long bucketStart, BigDecimal avg, BigDecimal min, BigDecimal max, int sampleCount) {

    /**
     * 构造并校验（{@code 03-database-design.md} §3.4 的库层约束同源）。
     *
     * <h2>⚠️⚠️ 不变式是<u>单向</u>的 —— 与 {@code 03} §3.1 的「双向」写法<u>刻意相反</u></h2>
     * <p><strong>只</strong>要求：{@code sampleCount == 0} ⇒ 三个值全 {@code null}。
     * ⚠️ <strong>反向（值全 null ⇒ count == 0）是<u>错</u>的</strong> —— 它会把
     * 「<strong>采了 3 次但一次也没读到</strong>」这种<strong>完全合法</strong>的状态判为非法，
     * 而那正是 {@code 03} §3.4 与 {@code 02} §6.1 要求<strong>保留</strong>的区分：
     * <ul>
     *   <li>「样本全是 NULL（采不到）」→ {@code count > 0} 而值全 null；</li>
     *   <li>「一个样本都没有（心跳没跑）」→ {@code count == 0} 而值全 null。</li>
     * </ul>
     * ⚠️ <strong>两者的区别<u>只</u>体现在这个计数上</strong> ——
     * 写成双向等值会让它们<strong>不可区分</strong>（而「未知 ≠ 否」是本模块最重要的一条）。
     *
     * <p>⚠️ <strong>已登记回写</strong>：{@code 03} §3.1 的 {@code ck_rollup_empty_bucket}
     * 原写成双向等值，其理由（「前端会画出有数据的空点」）<strong>与 §6.1 矛盾</strong>
     * （{@code avg} 为 null 时前端画的就是<strong>断点</strong>）——
     * 该约束须<strong>放宽成单向</strong>，见 §3.4。
     *
     * @throws IllegalArgumentException 参数自相矛盾
     */
    public MetricBucket {
        if (sampleCount < 0) {
            throw new IllegalArgumentException("样本数不能为负：" + sampleCount);
        }
        // ⚠️ 单向：没有样本 ⇒ 一定没有值。（反向不成立 —— 见上面的 javadoc。）
        boolean allNull = avg == null && min == null && max == null;
        if (sampleCount == 0 && !allNull) {
            throw new IllegalArgumentException(
                    "没有样本却带着聚合值：sampleCount=0，avg/min/max="
                            + avg + "/" + min + "/" + max);
        }
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new IllegalArgumentException("最小值不能大于最大值：" + min + " > " + max);
        }
    }

    /**
     * 「窗口内没有可用的值」。
     *
     * @return 三个值全为 {@code null} 时返回 {@code true}
     */
    public boolean empty() {
        return avg == null;
    }

    /**
     * 一个「空桶」（窗口内一个样本都没有）。
     *
     * @param bucketStart 桶起点
     * @return 空桶
     */
    public static MetricBucket emptyOf(long bucketStart) {
        return new MetricBucket(bucketStart, null, null, null, 0);
    }

    /**
     * 校验桶起点是否按某档位对齐。
     *
     * <p>⚠️ 与库层 {@code ck_rollup_bucket_aligned} 同一条规则（epoch 取模）。
     *
     * @param granularity 档位
     * @return 对齐返回 {@code true}
     */
    public boolean alignedTo(Granularity granularity) {
        // ⚠️ 两侧都是基本类型 long —— 不要写成 Objects.equals(Long, Long)：
        //    装箱比较是「假绿」的经典形态（MEMORY.md 5.8）。
        return bucketStart % granularity.seconds() == 0L;
    }
}
