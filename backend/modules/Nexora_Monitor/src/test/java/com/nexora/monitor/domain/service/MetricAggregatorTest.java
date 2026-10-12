package com.nexora.monitor.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.monitor.domain.model.Granularity;
import com.nexora.monitor.domain.model.MetricBucket;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.model.MetricSample;
import java.math.BigDecimal;
import java.util.List;
import java.util.TimeZone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * {@link MetricAggregator} 的用例（{@code 09-test-plan.md} 用例 300–319）。
 *
 * <h2>⚠️ 本类里<u>一半</u>是「反例」</h2>
 * <p>它们是<strong>刻意写红错误实现</strong>的：只写正例时，一个
 * 「对累计计数器直接求平均」的实现<strong>在其它用例下可能全绿</strong>
 * （{@code MEMORY.md} 2.2）—— 因此每条关键规则都配一条反例。
 */
class MetricAggregatorTest {

    /** 一条「读得到」的样本。 */
    private static MetricSample sample(long epochSecond, String value) {
        return new MetricSample(epochSecond, new BigDecimal(value));
    }

    /** 一条「采不到」的样本（值是 null，不是 0）。 */
    private static MetricSample missing(long epochSecond) {
        return new MetricSample(epochSecond, null);
    }

    @Nested
    @DisplayName("仪表：直接聚合（用例 300 / 308 / 309 / 310 / 311）")
    class Gauge {

        @Test
        @DisplayName("300 仪表指标直接聚合，avg/min/max 正确")
        void aggregatesGaugeDirectly() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.CPU_USAGE,
                            0L,
                            List.of(sample(0, "10"), sample(60, "20"), sample(120, "30")));

            assertThat(bucket.avg()).isEqualByComparingTo("20");
            assertThat(bucket.min()).isEqualByComparingTo("10");
            assertThat(bucket.max()).isEqualByComparingTo("30");
            assertThat(bucket.sampleCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("308 窗口内一个样本都没有 → sampleCount = 0 且三个值全 null")
        void emptyWindow() {
            MetricBucket bucket = MetricAggregator.aggregate(MetricKind.CPU_USAGE, 300L, List.of());

            assertThat(bucket.sampleCount()).isZero();
            assertThat(bucket.avg()).isNull();
            assertThat(bucket.min()).isNull();
            assertThat(bucket.max()).isNull();
            assertThat(bucket.empty()).isTrue();
        }

        @Test
        @DisplayName("309 窗口内样本全是 null（采不到）→ sampleCount > 0 而三个值全 null")
        void unreadableWindow() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.CPU_USAGE, 300L, List.of(missing(0), missing(60)));

            // ⚠️ 与 308 **必须分得开** —— 它们唯一的区别就是这个计数。
            assertThat(bucket.sampleCount()).isEqualTo(2);
            assertThat(bucket.avg()).isNull();
            assertThat(bucket.empty()).isTrue();
        }

        @Test
        @DisplayName("310 反例：把 null 当 0 → 断言 avg 是 null 而不是 0")
        void doesNotCoerceMissingToZero() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(MetricKind.CPU_USAGE, 0L, List.of(missing(0)));

            assertThat(bucket.avg()).as("「采不到」不能变成 0").isNull();
            assertThat(bucket.avg()).isNotEqualTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("311 窗口内样本都是 0（真的空闲）→ avg = 0（与 309 分得开）")
        void trulyIdleIsZero() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.CPU_USAGE, 0L, List.of(sample(0, "0"), sample(60, "0")));

            assertThat(bucket.avg()).isEqualByComparingTo("0");
            assertThat(bucket.sampleCount()).isEqualTo(2);
            // ⚠️ 与 309 的对比：两者的 `empty()` 都是 false？不 ——
            //    「真的空闲」有值（0），因此**不是** empty。
            assertThat(bucket.empty()).isFalse();
        }
    }

    @Nested
    @DisplayName("计数器：必须先差分（用例 301–307）")
    class Counter {

        @Test
        @DisplayName("301 计数器先差分再聚合，结果是速率（B/s）")
        void differentiatesBeforeAggregating() {
            // 累计值 1000 → 1600，间隔 60 秒 → 速率 10 B/s
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX, 0L, List.of(sample(0, "1000"), sample(60, "1600")));

            assertThat(bucket.avg()).isEqualByComparingTo("10");
        }

        @Test
        @DisplayName("302 反例：对计数器直接求平均 → 断言**不等于**那个值")
        void doesNotAverageRawCounters() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX, 0L, List.of(sample(0, "1000"), sample(60, "1600")));

            // 「平均累计字节数」= (1000 + 1600) / 2 = 1300 —— 它随机器运行时长单调增长，
            // 而曲线看起来完全正常（只是斜着涨）。
            assertThat(bucket.avg()).as("不能是平均累计字节数").isNotEqualByComparingTo("1300");
        }

        @Test
        @DisplayName("303 窗口内第一个点没有前驱 → 该点速率是 null（不是 0）")
        void firstPointHasNoPredecessor() {
            // 只有一个样本 → 没有任何 Δ → 没有可用速率。
            MetricBucket bucket =
                    MetricAggregator.aggregate(MetricKind.NETWORK_RX, 0L, List.of(sample(0, "1000")));

            assertThat(bucket.avg()).isNull();
            assertThat(bucket.avg()).isNotEqualTo(BigDecimal.ZERO);
            // ⚠️ 样本**存在**，因此计数是 1（不是 0）—— 与 308 分得开。
            assertThat(bucket.sampleCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("304 计数器回绕 / 重启归零（差分为负）→ 丢弃该点（null）")
        void dropsNegativeDelta() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX, 0L, List.of(sample(0, "1000"), sample(60, "100")));

            assertThat(bucket.avg()).isNull();
        }

        @Test
        @DisplayName("305 反例：取绝对值 → 断言**没有**出现那个巨大的假尖峰")
        void doesNotTakeAbsoluteValue() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX, 0L, List.of(sample(0, "1000"), sample(60, "100")));

            // 取绝对值会得到 (1000 - 100) / 60 = 15 B/s 的**假尖峰**。
            // ⚠️ 这里**不用** isNotEqualByComparingTo —— 它在 actual 为 null 时的行为
            //    不是「null ≠ 15」而是直接判失败（null 无法比较），会得到一条**误导**的红。
            assertThat(bucket.avg()).as("重启归零不能画成尖峰").isNull();
            assertThat(bucket.avg()).isNotEqualTo(new BigDecimal("15"));
        }

        @Test
        @DisplayName("306 采样间隔不均匀 → 速率 = Δ值 / Δ**实际**时间")
        void usesActualElapsedTime() {
            // 两段都是 10 B/s，但间隔不同（30 秒 / 90 秒）——
            // 若除以「期望的 60 秒」会得到 5 与 15。
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX,
                            0L,
                            List.of(sample(0, "0"), sample(30, "300"), sample(120, "1200")));

            assertThat(bucket.avg()).isEqualByComparingTo("10");
        }

        @Test
        @DisplayName("307 Δt 过大（中间漏采 10 分钟）→ 该点 = null")
        void dropsTooLargeGap() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX, 0L, List.of(sample(0, "0"), sample(600, "6000")));

            assertThat(bucket.avg()).isNull();
        }

        @Test
        @DisplayName("反例：Δ 恰好为 0 也应被接受（0 B/s 是合法速率）")
        void zeroDeltaIsAValidRate() {
            MetricBucket bucket =
                    MetricAggregator.aggregate(
                            MetricKind.NETWORK_RX, 0L, List.of(sample(0, "500"), sample(60, "500")));

            assertThat(bucket.avg()).isEqualByComparingTo("0");
        }
    }

    @Nested
    @DisplayName("跨档卷：必须加权（用例 316–319）")
    class Rollup {

        /** 一个已知的桶。 */
        private MetricBucket bucket(long start, String avg, int count) {
            BigDecimal value = new BigDecimal(avg);
            return new MetricBucket(start, value, value, value, count);
        }

        @Test
        @DisplayName("316 两个样本数不等的桶 (100.0, 1) + (10.0, 9) → 19.00")
        void weightsBySampleCount() {
            MetricBucket rolled =
                    MetricAggregator.rollup(0L, List.of(bucket(0, "100.0", 1), bucket(300, "10.0", 9)));

            // (100 × 1 + 10 × 9) / 10 = 19
            assertThat(rolled.avg()).isEqualByComparingTo("19.00");
            assertThat(rolled.sampleCount()).isEqualTo(10);
        }

        @Test
        @DisplayName("317 反例：avg(value_avg) 会得到 55.00 → 证明不加权是错的")
        void naiveAverageIsWrong() {
            MetricBucket rolled =
                    MetricAggregator.rollup(0L, List.of(bucket(0, "100.0", 1), bucket(300, "10.0", 9)));

            // (100 + 10) / 2 = 55 —— 差了近 3 倍，而两条曲线看起来都正常。
            assertThat(rolled.avg()).as("不能是 avg(avg)").isNotEqualByComparingTo("55.00");
            assertThat(rolled.avg()).isEqualByComparingTo("19.00");
        }

        @Test
        @DisplayName("318 min / max 可以直接卷（min(min) = min）")
        void minMaxRollDirectly() {
            MetricBucket low = new MetricBucket(0L, new BigDecimal("50"), new BigDecimal("10"),
                    new BigDecimal("80"), 4);
            MetricBucket high = new MetricBucket(300L, new BigDecimal("60"), new BigDecimal("55"),
                    new BigDecimal("99"), 4);

            MetricBucket rolled = MetricAggregator.rollup(0L, List.of(low, high));

            assertThat(rolled.min()).isEqualByComparingTo("10");
            assertThat(rolled.max()).isEqualByComparingTo("99");
        }

        @Test
        @DisplayName("⚠️ 加权只用「有值的子桶」—— 空桶的计数不能进分母")
        void emptyChildDoesNotBiasAverage() {
            MetricBucket emptyChild = MetricBucket.emptyOf(300L);
            MetricBucket rolled =
                    MetricAggregator.rollup(0L, List.of(bucket(0, "100.0", 1), emptyChild));

            // 若把空桶的 sampleCount(0) 也算进去，分母仍是 1 → 结果不变；
            // 但若空桶**有样本却采不到**（count > 0、avg = null），把它的计数放进分母会拉偏。
            MetricBucket unreadableChild =
                    new MetricBucket(300L, null, null, null, 9);
            MetricBucket biased =
                    MetricAggregator.rollup(0L, List.of(bucket(0, "100.0", 1), unreadableChild));

            assertThat(rolled.avg()).isEqualByComparingTo("100.0");
            assertThat(biased.avg()).as("采不到的子桶不能拉偏均值").isEqualByComparingTo("100.0");
            // ⚠️ 但计数**照实累加** —— 它回答的是「这一档采了几次」。
            assertThat(biased.sampleCount()).isEqualTo(10);
        }

        @Test
        @DisplayName("全部子桶都采不到 → avg 是 null（不是 0），计数照实累加")
        void allChildrenUnreadable() {
            MetricBucket rolled =
                    MetricAggregator.rollup(
                            0L,
                            List.of(
                                    new MetricBucket(0L, null, null, null, 2),
                                    new MetricBucket(300L, null, null, null, 3)));

            assertThat(rolled.avg()).isNull();
            assertThat(rolled.sampleCount()).isEqualTo(5);
        }

        @Test
        @DisplayName("没有子桶 → 空桶")
        void noChildren() {
            MetricBucket rolled = MetricAggregator.rollup(600L, List.of());

            assertThat(rolled.empty()).isTrue();
            assertThat(rolled.sampleCount()).isZero();
            assertThat(rolled.bucketStart()).isEqualTo(600L);
        }
    }

    @Nested
    @DisplayName("桶对齐：用 epoch 取模，与时区无关（用例 359）")
    class Alignment {

        @Test
        @DisplayName("359 三个时区下对齐结果相同")
        void alignmentIsTimezoneIndependent() {
            long epoch = 1_760_000_000L; // 与具体日期无关，只需是固定值
            long expected = Granularity.M5.alignDown(epoch);

            TimeZone original = TimeZone.getDefault();
            try {
                for (String zone : new String[] {"UTC", "Asia/Kolkata", "Asia/Kathmandu"}) {
                    TimeZone.setDefault(TimeZone.getTimeZone(zone));
                    assertThat(Granularity.M5.alignDown(epoch))
                            .as("时区 %s 下结果必须相同", zone)
                            .isEqualTo(expected);
                    assertThat(expected % Granularity.M5.seconds()).isZero();
                }
            } finally {
                TimeZone.setDefault(original);
            }
        }

        @Test
        @DisplayName("对齐是**向下**取整（12:07 落在 12:05 那个桶）")
        void alignsDown() {
            long twelveOhSeven = 1_760_000_000L / 300 * 300 + 7 * 60;

            assertThat(Granularity.M5.alignDown(twelveOhSeven))
                    .isEqualTo(Granularity.M5.alignDown(twelveOhSeven) / 300 * 300)
                    .isLessThan(twelveOhSeven);
        }
    }
}
