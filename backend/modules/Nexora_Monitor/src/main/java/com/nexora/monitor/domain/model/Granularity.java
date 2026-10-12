package com.nexora.monitor.domain.model;

/**
 * 聚合档位（{@code 02-domain-model.md} §六 / {@code 03-database-design.md} §三）。
 *
 * <h2>⚠️ 它是「<strong>存储</strong>结构」，不是「<strong>展示</strong>档位」</h2>
 * <p>本枚举对应 {@code §59} 的<strong>保留期</strong>（5m/30d、1h/180d、1d/2y）——
 * 而 {@code §42} 的「实时 / 5m / 15m / 1h / 6h / 24h / 7d / 30d」是
 * <strong>查询参数</strong>（前端的时间范围选择器），由服务端<strong>选档</strong>。
 *
 * <p>⚠️ <strong>把两者当成一个会得到「按展示档位建表」的荒谬设计</strong>（8 张表）——
 * 见 {@code 02} §7.3。
 *
 * <p>⚠️ <strong>没有 {@code RAW}</strong>：raw 就是 M10 的 7 天表
 * （{@code 00-scope} D6：本模块**不重复保留 raw**，否则同一份数据存两份、
 * 两份的清理策略会漂移）。「实时」档直接读 M10。
 */
public enum Granularity {

    /** 5 分钟桶（保留 30 天）。 */
    M5(300),

    /** 1 小时桶（保留 180 天）。 */
    H1(3600),

    /** 1 天桶（保留 2 年）。 */
    D1(86400);

    private final int seconds;

    Granularity(int seconds) {
        this.seconds = seconds;
    }

    /**
     * 桶宽（秒）。
     *
     * @return 秒数
     */
    public int seconds() {
        return seconds;
    }

    /**
     * 把时间戳<strong>向下对齐</strong>到本档位的桶起点。
     *
     * <h2>⚠️⚠️ 为什么用 {@code epoch} 算术，而不是 {@code extract(minute …)}</h2>
     * <p>实测（{@code 03-database-design.md} §3.2）：同一个时刻，
     * {@code extract(minute FROM timestamptz)} 在
     * {@code UTC} / {@code Asia/Kolkata} / {@code Asia/Kathmandu} 下
     * 分别给出 <strong>5 / 35 / 50</strong> ——
     * 而 PG 把 {@code date_part} 标成 <strong>IMMUTABLE</strong>，因此它
     * <strong>不会被 CHECK 拒绝</strong>，只是结果<strong>依赖会话时区</strong>。
     *
     * <p>→ 桶对齐<strong>一律用 epoch 秒数取模</strong>（epoch 是绝对秒数，与时区无关）。
     *
     * @param epochSeconds 时间戳（epoch 秒）
     * @return 桶起点的 epoch 秒
     */
    public long alignDown(long epochSeconds) {
        return Math.floorDiv(epochSeconds, seconds) * seconds;
    }
}
