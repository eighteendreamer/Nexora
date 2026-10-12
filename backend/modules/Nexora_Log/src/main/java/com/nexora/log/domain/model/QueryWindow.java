package com.nexora.log.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.log.domain.LogErrorCode;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 查询时间窗（{@code 02-domain-model.md} §六）—— <strong>必填</strong>，构造即完成
 * 「夹紧 / 拒绝」的<u>精确化</u>判定（{@code 09} §3.4 的判据：**用户可控的错 → 拒绝；
 * 不可控的资源边界 → 夹紧**）。
 *
 * <table border="1">
 *   <caption>四个边界</caption>
 *   <tr><th>边界</th><th>处置</th><th>为什么</th></tr>
 *   <tr><td>{@code to <= from}</td><td><strong>400</strong></td>
 *       <td>请求自相矛盾（用户可控）</td></tr>
 *   <tr><td>跨度 &gt; {@code maxSpanHours}</td><td><strong>400</strong></td>
 *       <td>用户可控的错 —— 拒绝优于静默截断（否则「以为查全了」）</td></tr>
 *   <tr><td>{@code from} 早于保留期</td><td><strong>夹紧</strong></td>
 *       <td>保留期是<strong>客观事实</strong>（Loki 的 compactor 在删），用户不能决定它</td></tr>
 *   <tr><td>{@code to} 晚于 now</td><td><strong>夹紧到 now</strong></td>
 *       <td>未来没有日志；夹紧让「时钟偏差」不至于报错</td></tr>
 * </table>
 *
 * <h2>⚠️ 为什么是 class 而不是 record</h2>
 * <p>校验需要<strong>四个额外参数</strong>（保留期 / 跨度上限 / 基准时刻 / 来自哪里），
 * 而 Java record 的 canonical 构造器<strong>只能恰好是记录分量</strong>——
 * 「带额外参数的构造器」不合法（会编译失败）。若改成「canonical 不校验、工厂才校验」，
 * 公开的 canonical 就成了一扇<strong>绕过夹紧的后门</strong>。
 * → 私有构造 + 静态工厂：<strong>能被构造出来的时间窗，一定是已经判过/夹过的</strong>。
 */
public final class QueryWindow {

    private final Instant from;
    private final Instant to;

    /**
     * 私有构造（只有工厂能调 —— 见类注释）。
     *
     * @param from 起点（已夹紧）
     * @param to   终点（已夹紧）
     */
    private QueryWindow(Instant from, Instant to) {
        this.from = from;
        this.to = to;
    }

    /**
     * 构造并判定（见类注释的边界表）。
     *
     * @param from          起点
     * @param to            终点
     * @param retentionDays 保留期（天）—— {@code from} 早于 {@code now - retentionDays} 时夹紧
     * @param maxSpanHours  单次跨度上限（小时）—— 超出则 400
     * @param now           当前时刻（注入以便测试）
     * @return 时间窗
     * @throws NexoraException 参数非法（400 {@code LOG_QUERY_INVALID}）
     */
    public static QueryWindow of(
            Instant from, Instant to, int retentionDays, int maxSpanHours, Instant now) {
        if (from == null || to == null) {
            throw new NexoraException(LogErrorCode.LOG_QUERY_INVALID, "时间区间必填（from / to）");
        }
        if (!to.isAfter(from)) {
            throw new NexoraException(LogErrorCode.LOG_QUERY_INVALID, "结束时间必须晚于起始时间");
        }
        if (Duration.between(from, to).toHours() > maxSpanHours) {
            // ⚠️ 用户可控的错 → **拒绝**（不是夹紧）：静默截断会让用户「以为查全了」。
            throw new NexoraException(
                    LogErrorCode.LOG_QUERY_INVALID,
                    "单次查询区间上限 " + maxSpanHours + " 小时，请缩小范围后重试");
        }
        Instant earliest = now.minus(Duration.ofDays(retentionDays));
        return new QueryWindow(
                from.isBefore(earliest) ? earliest : from,
                to.isAfter(now) ? now : to);
    }

    /**
     * ⚠️ 窗口是否「空」（夹紧之后 {@code from ≥ to}）。
     *
     * <p>场景：请求的整个区间<strong>早于保留期</strong>（如保留 30 天、查 40 天前的那一小时内）——
     * 夹紧把 {@code from} 提到保留期边界后，它<strong>越过了 {@code to}</strong>。
     * <p>⚠️ 这是<strong>正常结果</strong>（区间在保留期外 = 没有数据），不是 400：
     * 调用方（检索服务）见到空窗口<strong>直接返回空页、不向 Loki 发查询</strong>
     * （倒着的 start/end 会被 Loki 拒绝）。
     */
    public boolean isEmpty() {
        return !to.isAfter(from);
    }

    /**
     * 由「已知合法」的两端构造（供<strong>内部生成</strong>的二次查询 —— 如上下文展开 —— 使用）。
     *
     * <p>⚠️ 仍然校验 {@code to > from}（这条在任何场景都成立）；
     * 保留期与跨度上限不再重判（首次查询已判过，而二次查询的窗口更小）；
     * {@code to} 仍夹到「此刻」（未来没有日志）。
     *
     * @param from 起点
     * @param to   终点
     * @return 时间窗
     */
    public static QueryWindow ofClamped(Instant from, Instant to) {
        if (from == null || to == null || !to.isAfter(from)) {
            throw new NexoraException(LogErrorCode.LOG_QUERY_INVALID, "时间区间非法");
        }
        Instant now = Instant.now();
        return new QueryWindow(from, to.isAfter(now) ? now : to);
    }

    /** @return 起点 */
    public Instant from() {
        return from;
    }

    /** @return 终点 */
    public Instant to() {
        return to;
    }

    /**
     * 窗口跨度（秒）—— 供评估的 Loki 聚合查询用。
     *
     * @return 秒数
     */
    public long spanSeconds() {
        return Duration.between(from, to).toSeconds();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof QueryWindow window)) {
            return false;
        }
        return from.equals(window.from) && to.equals(window.to);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to);
    }

    @Override
    public String toString() {
        return "QueryWindow[" + from + " ~ " + to + "]";
    }
}
