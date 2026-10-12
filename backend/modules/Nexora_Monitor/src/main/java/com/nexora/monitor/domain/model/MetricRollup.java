package com.nexora.monitor.domain.model;

import java.util.Objects;

/**
 * 一个聚合桶<strong>连同它的坐标</strong>（{@code 03-database-design.md} §三）。
 *
 * <h2>⚠️ 为什么它不是一个更大的 record</h2>
 * <p>{@link MetricBucket} 是「<strong>值</strong>」（三个统计量 + 样本数，带自己的不变式），
 * 而本记录是「<strong>值 + 它在哪个格子里</strong>」。分开的理由：
 * <ul>
 *   <li>{@code MetricAggregator} 只认识「值」—— 它<strong>不该</strong>知道租户与服务器；</li>
 *   <li>仓储只认识「坐标」—— 它<strong>不该</strong>关心统计量怎么算。</li>
 * </ul>
 * 合成一个会让聚合器被迫接收它用不到的四个字段（而它们<strong>只能被原样传回</strong>）。
 *
 * <h2>⚠️ {@code dimension} 用 {@code ''} 而不是 {@code null}</h2>
 * <p>它进唯一索引 {@code uk_rollup} —— PG 里<strong>两个 NULL 互不相等</strong>，
 * 用 {@code null} 表示「无维度」会让<strong>去重完全失效</strong>
 * （同一个桶能插无数行，而界面上只表现为「曲线在那里略密」）。
 * ⚠️ 因此本记录在构造器里<strong>把 {@code null} 归一成 {@code ''}</strong> ——
 * 让调用方**不可能**造出一个会破坏去重的对象（{@code 03} §3.3）。
 *
 * @param tenantId    租户标识
 * @param serverId    服务器标识
 * @param kind        指标
 * @param dimension   细分（挂载点 / 网卡 / 设备），无维度时是 <strong>空串</strong>
 * @param granularity 档位
 * @param bucket      桶的值
 */
public record MetricRollup(
        long tenantId,
        long serverId,
        MetricKind kind,
        String dimension,
        Granularity granularity,
        MetricBucket bucket) {

    /** {@code dimension} 的长度上限，与库层 {@code dimension varchar(128)} 一致。 */
    public static final int DIMENSION_MAX_LENGTH = 128;

    /**
     * 构造并归一化。
     *
     * @throws NullPointerException    租户 / 服务器 / 指标 / 档位 / 桶为空
     * @throws IllegalArgumentException 租户或服务器非正，或 dimension 超长
     */
    public MetricRollup {
        Objects.requireNonNull(kind, "指标不可为空");
        Objects.requireNonNull(granularity, "档位不可为空");
        Objects.requireNonNull(bucket, "桶不可为空");
        if (tenantId <= 0) {
            throw new IllegalArgumentException("租户标识必须为正数：" + tenantId);
        }
        if (serverId <= 0) {
            throw new IllegalArgumentException("服务器标识必须为正数：" + serverId);
        }
        // ⚠️ null → ''：这是「可空列进唯一索引会让去重失效」的唯一防线。
        dimension = dimension == null ? "" : dimension;
        if (dimension.length() > DIMENSION_MAX_LENGTH) {
            throw new IllegalArgumentException(
                    "dimension 不能超过 " + DIMENSION_MAX_LENGTH + " 个字符");
        }
        // ⚠️ 桶起点必须按档位对齐 —— 与库层 ck_rollup_bucket_aligned 同源。
        if (!bucket.alignedTo(granularity)) {
            throw new IllegalArgumentException(
                    "桶起点未按 " + granularity + " 对齐：" + bucket.bucketStart());
        }
    }

    /**
     * 该指标是否<strong>需要</strong>维度。
     *
     * <p>⚠️ 需要维度却传了空串 = 「不知道是哪一条」——
     * 那是<strong>语义错误</strong>，而库层拦不住（{@code ''} 是合法值）。
     *
     * @return 需要维度但没给时返回 {@code false}
     */
    public boolean dimensionMatchesKind() {
        return kind.needsDimension() == !dimension.isEmpty();
    }
}
