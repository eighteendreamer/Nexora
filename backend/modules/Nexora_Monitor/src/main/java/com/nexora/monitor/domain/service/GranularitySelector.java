package com.nexora.monitor.domain.service;

import com.nexora.monitor.domain.model.Granularity;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 选档器（{@code 02-domain-model.md} §7.3）。<strong>纯函数</strong>。
 *
 * <h2>⚠️⚠️ 「保留档位」≠「展示档位」—— 本类处理的是<u>后者</u></h2>
 * <table border="1">
 *   <caption>两个不同的东西</caption>
 *   <tr><th>来源</th><th>内容</th><th>性质</th></tr>
 *   <tr><td>{@code §59}（保留）</td><td>Raw 7d / 5m 30d / 1h 180d / 1d 2y</td>
 *       <td><strong>存储结构</strong>（{@link Granularity} 的三个取值）</td></tr>
 *   <tr><td>{@code §42}（展示）</td><td>实时 / 5m / 15m / 1h / 6h / 24h / 7d / 30d</td>
 *       <td><strong>查询参数</strong>（前端的时间范围选择器）</td></tr>
 * </table>
 * ⚠️ <strong>把两者当成一个会得到一个「按展示档位建表」的荒谬设计</strong>（8 张表）。
 *
 * <h2>⚠️ 客户端说「我要多少个点」，服务端选档</h2>
 * <p>因此主参数是 {@code maxPoints} 而不是 {@code granularity} ——
 * 否则客户端要自己知道「过去 24h 该用哪一档」，而那是<strong>服务端的领域知识</strong>。
 *
 * <h2>⚠️ 规则：取「点数 ≤ maxPoints」的<u>最小</u>档位</h2>
 * <p>{@code maxPoints} 是<strong>上限</strong>而不是目标值 ——
 * 选一个点数超过它的档位等于<strong>无视客户端的请求</strong>。
 * <p>⚠️ 三个档位都装不下时选 {@link Granularity#D1}（最粗的一档）——
 * 「给太少」比「给太多把浏览器拖死」安全。
 */
public final class GranularitySelector {

    /** 默认的目标点数上限（{@code 04} §3.1）。 */
    public static final int DEFAULT_MAX_POINTS = 500;

    /** {@code maxPoints} 的硬上限 —— 防「一次拉 100 万个点」。 */
    public static final int MAX_MAX_POINTS = 2000;

    /** 三个档位从细到粗（<strong>顺序即优先级</strong>）。 */
    private static final Granularity[] BY_FINENESS = {
        Granularity.M5, Granularity.H1, Granularity.D1
    };

    private GranularitySelector() {
    }

    /**
     * 选一个档位。
     *
     * @param from      起始时刻（含）
     * @param to        结束时刻（不含）
     * @param maxPoints 目标点数上限（1–{@value #MAX_MAX_POINTS}）
     * @return 档位
     * @throws NullPointerException     时刻为空
     * @throws IllegalArgumentException 时间范围非法或 {@code maxPoints} 越界
     */
    public static Granularity select(Instant from, Instant to, int maxPoints) {
        Objects.requireNonNull(from, "起始时刻不可为空");
        Objects.requireNonNull(to, "结束时刻不可为空");
        if (!from.isBefore(to)) {
            throw new IllegalArgumentException("起始时刻必须早于结束时刻：" + from + " >= " + to);
        }
        if (maxPoints < 1 || maxPoints > MAX_MAX_POINTS) {
            throw new IllegalArgumentException(
                    "目标点数必须在 1 到 " + MAX_MAX_POINTS + " 之间，实际：" + maxPoints);
        }
        long windowSeconds = Duration.between(from, to).getSeconds();
        for (Granularity candidate : BY_FINENESS) {
            // ⚠️ 向上取整：窗口恰好等于一个桶宽时要得到 1 个点，而不是 0。
            long points = (windowSeconds + candidate.seconds() - 1) / candidate.seconds();
            if (points <= maxPoints) {
                return candidate;
            }
        }
        // 三个档位都装不下（只可能是「窗口 > 2000 天」）→ 用最粗的一档。
        return Granularity.D1;
    }

    /**
     * 用默认上限选档。
     *
     * @param from 起始时刻
     * @param to   结束时刻
     * @return 档位
     */
    public static Granularity select(Instant from, Instant to) {
        return select(from, to, DEFAULT_MAX_POINTS);
    }
}
