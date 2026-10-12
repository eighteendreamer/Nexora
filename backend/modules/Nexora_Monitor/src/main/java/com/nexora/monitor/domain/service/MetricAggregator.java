package com.nexora.monitor.domain.service;

import com.nexora.monitor.domain.model.MetricAggregation;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricSample;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 聚合器（{@code 02-domain-model.md} §7.2，用例 300–319）。<strong>纯函数</strong>。
 *
 * <h2>⚠️⚠️ 计数器必须先<u>差分</u>，仪表才能直接聚合</h2>
 * <p>{@code net_json[].rxBytes} 是<strong>自开机起的累计值</strong>。
 * 对它直接求平均会得到一个「平均累计字节数」—— 它<strong>随机器运行时长单调增长</strong>，
 * 而曲线看起来<strong>完全正常</strong>（只是斜着涨）。因此：
 * <ul>
 *   <li>{@link MetricAggregation#GAUGE} → 直接 {@code avg} / {@code min} / {@code max}；</li>
 *   <li>{@link MetricAggregation#COUNTER} → <strong>先在相邻样本间差分求速率，再对速率聚合</strong>。</li>
 * </ul>
 *
 * <h2>⚠️ 差分的三个边界（{@code 01} D104）</h2>
 * <ol>
 *   <li><strong>第一个点没有前驱</strong> → 该点速率是 <strong>{@code null}</strong>，<strong>不是 0</strong>
 *       （与 M10 的「采不到写 NULL」同一条判据）；</li>
 *   <li><strong>差分为负</strong>（计数器回绕 / 重启归零）→ <strong>丢弃该点</strong>，
 *       ⚠️ <strong>不是取绝对值</strong>（取绝对值会画出一个巨大的<strong>假尖峰</strong>）；</li>
 *   <li><strong>采样间隔不均匀</strong> → 速率 = Δ值 / <strong>Δ实际时间</strong>，
 *       <strong>不是</strong>除以「期望的 60 秒」；⚠️ Δt 超过 {@link #MAX_GAP_SECONDS} 时同样置 {@code null}。</li>
 * </ol>
 *
 * <h2>⚠️⚠️ 跨档卷上去必须<u>加权</u>（2026-10-11 实测）</h2>
 * <p>两个样本数不等的桶 {@code (100.0, 1 个样本)} 与 {@code (10.0, 9 个样本)}：
 * <table border="1">
 *   <caption>加权与不加权</caption>
 *   <tr><th>算法</th><th>结果</th></tr>
 *   <tr><td>{@code avg(value_avg)}</td><td>❌ <strong>55.00</strong></td></tr>
 *   <tr><td>{@code Σ(avg × count) / Σ(count)}</td><td>✅ <strong>19.00</strong></td></tr>
 * </table>
 * ⚠️ <strong>差了近 3 倍，而两条曲线看起来都正常。</strong>
 * <p>⚠️ {@code min} / {@code max} <strong>可以直接卷</strong>（{@code min(min) = min}）——
 * <strong>只有 {@code avg} 要加权</strong>。
 */
public final class MetricAggregator {

    /**
     * 相邻样本的最大时间差（秒）—— 超过则认为「中间漏采」。
     *
     * <p>⚠️ 5 分钟：M10 的心跳周期是 60 秒，因此 5 倍于周期还没来一次，
     * 那个速率<strong>在统计上没意义</strong>（它会把 10 分钟的流量算成 1 秒的速率）。
     */
    public static final long MAX_GAP_SECONDS = 300;

    /** 速率的精度（小数位）。 */
    private static final int RATE_SCALE = 6;

    private MetricAggregator() {
    }

    /**
     * 把一批原始样本聚合成一个桶。
     *
     * @param kind        指标（决定「仪表 vs 计数器」）
     * @param bucketStart 桶起点（epoch 秒，已按档位对齐）
     * @param samples     窗口内的原始样本（<strong>按时间升序</strong>）
     * @return 聚合桶
     * @throws NullPointerException 参数为空
     */
    public static MetricBucket aggregate(
            MetricKind kind, long bucketStart, List<MetricSample> samples) {
        Objects.requireNonNull(kind, "指标不可为空");
        Objects.requireNonNull(samples, "样本不可为空");
        if (samples.isEmpty()) {
            // ⚠️ 「一个样本都没有」（心跳没跑）→ sampleCount = 0 且值全 null。
            return MetricBucket.emptyOf(bucketStart);
        }
        List<BigDecimal> values =
                kind.aggregation() == MetricAggregation.COUNTER
                        ? ratesOf(samples)
                        : presentValuesOf(samples);
        // ⚠️ sampleCount 是**窗口内的样本行数**（不是「非空值的个数」）——
        //    「样本全是 null（采不到）」与「一个样本都没有（心跳没跑）」必须分得开，
        //    而它们唯一的区别就是这个计数（03-database-design §3.4）。
        return bucketOf(bucketStart, values, samples.size());
    }

    /**
     * 把低档位的桶<strong>加权卷</strong>成高档位的一个桶。
     *
     * <p>⚠️ <strong>权重只用「有值的子桶」</strong>：子桶的 {@code avg} 为 {@code null}
     * 意味着它<strong>没有可用的值</strong>，把它的 {@code sampleCount} 放进分母
     * 会把均值<strong>系统性拉偏</strong>（而结果看起来仍然「正常」）。
     *
     * <p>⚠️ 结果的 {@code sampleCount} 是<strong>全部</strong>子桶之和 ——
     * 它回答「这一档采了几次」，与 {@code avg} 回答的「值是多少」是<strong>两个问题</strong>。
     *
     * @param bucketStart 目标桶起点（epoch 秒，已按目标档位对齐）
     * @param children    子桶（低一档）
     * @return 聚合桶
     * @throws NullPointerException 参数为空
     */
    public static MetricBucket rollup(long bucketStart, List<MetricBucket> children) {
        Objects.requireNonNull(children, "子桶不可为空");
        if (children.isEmpty()) {
            return MetricBucket.emptyOf(bucketStart);
        }
        long totalCount = 0L;
        BigDecimal weightedSum = BigDecimal.ZERO;
        long weightedCount = 0L;
        BigDecimal min = null;
        BigDecimal max = null;
        for (MetricBucket child : children) {
            totalCount += child.sampleCount();
            if (child.avg() != null) {
                weightedSum =
                        weightedSum.add(child.avg().multiply(BigDecimal.valueOf(child.sampleCount())));
                weightedCount += child.sampleCount();
            }
            // ⚠️ min / max **可以直接卷** —— 不需要加权（min(min) = min）。
            if (child.min() != null && (min == null || child.min().compareTo(min) < 0)) {
                min = child.min();
            }
            if (child.max() != null && (max == null || child.max().compareTo(max) > 0)) {
                max = child.max();
            }
        }
        BigDecimal avg =
                weightedCount == 0L
                        ? null
                        : weightedSum.divide(BigDecimal.valueOf(weightedCount), RATE_SCALE,
                                RoundingMode.HALF_UP);
        if (avg == null && min == null && max == null) {
            // ⚠️ 用构造器而不是 new MetricBucket(...) 直接给 ——
            //    它带双向不变式（sampleCount 与「值全 null」必须自洽）。
            return totalCount == 0L
                    ? MetricBucket.emptyOf(bucketStart)
                    : new MetricBucket(bucketStart, null, null, null, Math.toIntExact(totalCount));
        }
        return new MetricBucket(
                bucketStart, avg, min, max, Math.toIntExact(Math.max(totalCount, 1L)));
    }

    /**
     * 取样本里<strong>非空</strong>的值（仪表用）。
     *
     * @param samples 样本
     * @return 非空值
     */
    private static List<BigDecimal> presentValuesOf(List<MetricSample> samples) {
        List<BigDecimal> values = new ArrayList<>(samples.size());
        for (MetricSample sample : samples) {
            if (!sample.missing()) {
                values.add(sample.value());
            }
        }
        return values;
    }

    /**
     * 在相邻样本间差分求速率（计数器用）。
     *
     * @param samples 按时间升序的样本
     * @return 可用的速率（已丢弃三个边界上的点）
     */
    private static List<BigDecimal> ratesOf(List<MetricSample> samples) {
        List<BigDecimal> rates = new ArrayList<>(Math.max(samples.size() - 1, 0));
        for (int i = 1; i < samples.size(); i++) {
            MetricSample previous = samples.get(i - 1);
            MetricSample current = samples.get(i);
            // 边界 1：任一端没有值 → 这个点判不了（不是 0）。
            if (previous.missing() || current.missing()) {
                continue;
            }
            long deltaSeconds = current.epochSecond() - previous.epochSecond();
            // 边界 3：Δt ≤ 0（乱序 / 同刻）或过大（漏采）→ 速率没有统计意义。
            if (deltaSeconds <= 0L || deltaSeconds > MAX_GAP_SECONDS) {
                continue;
            }
            BigDecimal delta = current.value().subtract(previous.value());
            // 边界 2：回绕 / 重启归零 → **丢弃**，不是取绝对值。
            if (delta.signum() < 0) {
                continue;
            }
            rates.add(delta.divide(
                    BigDecimal.valueOf(deltaSeconds), RATE_SCALE, RoundingMode.HALF_UP));
        }
        return rates;
    }

    /**
     * 由一批值构造桶。
     *
     * @param bucketStart 桶起点
     * @param values      参与聚合的值（可空列表）
     * @param sampleCount 窗口内的<strong>样本行数</strong>
     * @return 聚合桶
     */
    private static MetricBucket bucketOf(long bucketStart, List<BigDecimal> values, int sampleCount) {
        if (values.isEmpty()) {
            // ⚠️ 有样本但值全 null（采不到）—— 与「没有样本」**刻意不同**。
            return new MetricBucket(bucketStart, null, null, null, sampleCount);
        }
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal min = values.get(0);
        BigDecimal max = values.get(0);
        for (BigDecimal value : values) {
            sum = sum.add(value);
            if (value.compareTo(min) < 0) {
                min = value;
            }
            if (value.compareTo(max) > 0) {
                max = value;
            }
        }
        BigDecimal avg = sum.divide(
                BigDecimal.valueOf(values.size()), RATE_SCALE, RoundingMode.HALF_UP);
        return new MetricBucket(bucketStart, avg, min, max, sampleCount);
    }
}
