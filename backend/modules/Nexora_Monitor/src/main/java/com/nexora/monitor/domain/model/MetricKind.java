package com.nexora.monitor.domain.model;

/**
 * 指标种类（{@code 02-domain-model.md} §7.1，**恰好 15 个**）。
 *
 * <h2>⚠️ 它是<u>封闭集</u>，不是可自由扩展的注册表</h2>
 * <p>因为<strong>每一项都要有对应的 M10 采集列</strong>，而<strong>采集在 M10</strong>
 * （{@code 00-scope} §二）—— 加一个指标意味着<strong>先扩 M10 的采集</strong>
 * （{@code V1004} 就是为此加的）。
 *
 * <h2>⚠️⚠️ 与 {@link ProbeKind} 的同名概念<u>不是一回事</u></h2>
 * <p>{@link #TCP_CONNECTIONS} 是<strong>读数</strong>（已建立的连接数），
 * 而 {@link ProbeKind#TCP} 是<strong>动作</strong>（建连探测）。
 *
 * <h2>⚠️ 数量是「数出来的」，不是推断的（{@code MEMORY.md} 1.2）</h2>
 * <p>{@code 02} §7.1 的映射表<strong>逐行数</strong>：
 * CPU 1 + 负载 3 + 内存 1 + 交换 1 + 磁盘用量 1 + 磁盘 IO 2 + 网络字节 2 +
 * 网络包 2 + TCP 连接 1 + 进程 1 = <strong>15</strong>。
 * ⚠️ 设计稿正文里写的「10 个」是 <strong>D4 扩采集之前的旧数</strong> ——
 * 已按实测数<strong>回写</strong>（{@code 02} §六、{@code 09} 用例 345）。
 */
public enum MetricKind {

    /** CPU 使用率（%）。 */
    CPU_USAGE("CPU_USAGE", "%", MetricAggregation.GAUGE, false),

    /** 1 分钟负载。 */
    LOAD_1("LOAD_1", "", MetricAggregation.GAUGE, false),

    /** 5 分钟负载。 */
    LOAD_5("LOAD_5", "", MetricAggregation.GAUGE, false),

    /** 15 分钟负载。 */
    LOAD_15("LOAD_15", "", MetricAggregation.GAUGE, false),

    /** 可用内存（KB）。 */
    MEMORY_AVAILABLE("MEMORY_AVAILABLE", "KB", MetricAggregation.GAUGE, false),

    /** 可用交换区（KB）。 */
    SWAP_FREE("SWAP_FREE", "KB", MetricAggregation.GAUGE, false),

    /** 磁盘已用（KB）—— ⚠️ <strong>按挂载点分维度</strong>。 */
    DISK_USED("DISK_USED", "KB", MetricAggregation.GAUGE, true),

    /** 磁盘读字节速率（B/s）—— ⚠️ 按<strong>设备</strong>分维度。 */
    DISK_IO_READ("DISK_IO_READ", "B/s", MetricAggregation.COUNTER, true),

    /** 磁盘写字节速率（B/s）—— ⚠️ 按<strong>设备</strong>分维度。 */
    DISK_IO_WRITE("DISK_IO_WRITE", "B/s", MetricAggregation.COUNTER, true),

    /** 网络接收速率（B/s）—— ⚠️ 按<strong>网卡</strong>分维度。 */
    NETWORK_RX("NETWORK_RX", "B/s", MetricAggregation.COUNTER, true),

    /** 网络发送速率（B/s）—— ⚠️ 按<strong>网卡</strong>分维度。 */
    NETWORK_TX("NETWORK_TX", "B/s", MetricAggregation.COUNTER, true),

    /** 网络接收包速率（包/s）—— ⚠️ 按<strong>网卡</strong>分维度。 */
    NETWORK_RX_PACKETS("NETWORK_RX_PACKETS", "pkt/s", MetricAggregation.COUNTER, true),

    /** 网络发送包速率（包/s）—— ⚠️ 按<strong>网卡</strong>分维度。 */
    NETWORK_TX_PACKETS("NETWORK_TX_PACKETS", "pkt/s", MetricAggregation.COUNTER, true),

    /** 已建立的 TCP 连接数。 */
    TCP_CONNECTIONS("TCP_CONNECTIONS", "", MetricAggregation.GAUGE, false),

    /** 进程总数。 */
    PROCESS_COUNT("PROCESS_COUNT", "", MetricAggregation.GAUGE, false);

    private final String code;
    private final String unit;
    private final MetricAggregation aggregation;
    private final boolean needsDimension;

    MetricKind(String code, String unit, MetricAggregation aggregation, boolean needsDimension) {
        this.code = code;
        this.unit = unit;
        this.aggregation = aggregation;
        this.needsDimension = needsDimension;
    }

    /**
     * 对外的码（与 {@code metric_kind} 列一致）。
     *
     * @return 码
     */
    public String code() {
        return code;
    }

    /**
     * 单位（前端图表的 y 轴）。
     *
     * @return 单位，无量纲时为空串
     */
    public String unit() {
        return unit;
    }

    /**
     * 聚合方式。
     *
     * @return 聚合方式
     */
    public MetricAggregation aggregation() {
        return aggregation;
    }

    /**
     * 是否需要 {@code dimension}（同一指标下的细分：挂载点 / 设备 / 网卡）。
     *
     * @return 需要返回 {@code true}
     */
    public boolean needsDimension() {
        return needsDimension;
    }
}
