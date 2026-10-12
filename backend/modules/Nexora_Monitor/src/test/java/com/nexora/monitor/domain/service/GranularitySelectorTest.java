package com.nexora.monitor.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.monitor.domain.model.Granularity;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link GranularitySelector} 的用例（{@code 09-test-plan.md} 用例 361–366）。
 */
class GranularitySelectorTest {

    private static final Instant TO = Instant.parse("2026-10-11T04:05:00Z");

    /** 从 {@code TO} 往前推一段的窗口。 */
    private static Instant from(Duration window) {
        return TO.minus(window);
    }

    @Test
    @DisplayName("361 过去 24h + maxPoints=500 → M5（288 个点 ≤ 500）")
    void selectsM5ForOneDay() {
        assertThat(GranularitySelector.select(from(Duration.ofHours(24)), TO, 500))
                .isEqualTo(Granularity.M5);
    }

    @Test
    @DisplayName("362 过去 7d + maxPoints=500 → H1（168 个点；M5 会给 2016 个，超了）")
    void selectsH1ForOneWeek() {
        assertThat(GranularitySelector.select(from(Duration.ofDays(7)), TO, 500))
                .isEqualTo(Granularity.H1);
    }

    @Test
    @DisplayName("363 过去 30d + maxPoints=500 → 只能是 H1 或 D1")
    void selectsH1OrD1ForOneMonth() {
        Granularity selected = GranularitySelector.select(from(Duration.ofDays(30)), TO, 500);

        assertThat(selected).isIn(Granularity.H1, Granularity.D1);
    }

    @Test
    @DisplayName("⚠️ 选出的档位**必须**让点数 ≤ maxPoints（这是上限，不是目标值）")
    void neverExceedsMaxPoints() {
        for (int maxPoints : new int[] {10, 50, 200, 500, 2000}) {
            for (Duration window :
                    new Duration[] {
                        Duration.ofHours(1), Duration.ofHours(24), Duration.ofDays(7),
                        Duration.ofDays(30), Duration.ofDays(365)
                    }) {
                Granularity selected = GranularitySelector.select(from(window), TO, maxPoints);
                long points = (window.getSeconds() + selected.seconds() - 1) / selected.seconds();
                long bestPossible =
                        (window.getSeconds() + Granularity.D1.seconds() - 1)
                                / Granularity.D1.seconds();
                if (bestPossible > maxPoints) {
                    // ⚠️ 连最粗的档位都装不下 → 只能用 D1（「给太少」比「拖死浏览器」安全）。
                    assertThat(selected).isEqualTo(Granularity.D1);
                    continue;
                }
                assertThat(points)
                        .as("窗口 %s / maxPoints %d → %s 给出 %d 个点", window, maxPoints, selected, points)
                        .isLessThanOrEqualTo(maxPoints);
            }
        }
    }

    @Test
    @DisplayName("默认上限是 500")
    void defaultMaxPoints() {
        assertThat(GranularitySelector.select(from(Duration.ofHours(24)), TO))
                .isEqualTo(GranularitySelector.select(from(Duration.ofHours(24)), TO, 500));
    }

    @ParameterizedTest(name = "maxPoints = {0} → 拒绝")
    @ValueSource(ints = {0, -1, 2001})
    @DisplayName("365 maxPoints 越界（0 / 2001）→ 拒绝")
    void maxPointsOutOfRange(int maxPoints) {
        assertThatThrownBy(() -> GranularitySelector.select(from(Duration.ofHours(1)), TO, maxPoints))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("366 from >= to → 拒绝（相等也不行）")
    void invalidRange() {
        assertThatThrownBy(() -> GranularitySelector.select(TO, TO, 500))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GranularitySelector.select(TO.plusSeconds(1), TO, 500))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("窗口恰好等于一个桶宽 → 1 个点（不是 0）")
    void exactBucketWidthYieldsOnePoint() {
        // 向上取整：5 分钟窗口 → 1 个 M5 点。
        assertThat(GranularitySelector.select(from(Duration.ofMinutes(5)), TO, 500))
                .isEqualTo(Granularity.M5);
    }

    @Test
    @DisplayName("⚠️ 三个档位都装不下时用最粗的一档（给太少比拖死浏览器安全）")
    void fallsBackToCoarsest() {
        // 2000 天 / maxPoints=1 → M5 给 576000 个点、H1 给 48000 个、D1 给 2000 个，全都超。
        assertThat(GranularitySelector.select(from(Duration.ofDays(2000)), TO, 1))
                .isEqualTo(Granularity.D1);
    }
}
