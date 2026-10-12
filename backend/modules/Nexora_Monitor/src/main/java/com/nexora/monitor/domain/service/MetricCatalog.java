package com.nexora.monitor.domain.service;

import com.nexora.monitor.domain.model.MetricKind;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * 指标目录：{@link MetricKind} ↔ <strong>M10 的采集列</strong>
 * （{@code 02-domain-model.md} §7.1，用例 369–375）。
 *
 * <h2>⚠️ 它是「一个封闭集 + 一张映射表」，<u>不是</u>可自由扩展的注册表</h2>
 * <p>每一项<strong>都要有对应的采集列</strong>，而<strong>采集在 M10</strong>
 * （{@code 00-scope} §二）—— 加一个指标意味着<strong>先扩 M10 的采集</strong>。
 *
 * <h2>⚠️ 为什么「M10 的列名」可以出现在领域层</h2>
 * <p>{@code 01} D101 说「不要把数据源的表结构泄漏进领域层」—— 那条约束针对的是
 * <strong>端口的签名</strong>（{@code MetricQueryPort} 收的是「已降维的问题」，
 * 不是「表的形状」）。
 *
 * <p>而「指标 ↔ 源列」这个<strong>耦合本身是存在的</strong>：无论放在哪一层，
 * 总得有人知道「{@code CPU_USAGE} 读 {@code cpu_usage_pct}」。
 * 本类的价值是把这个耦合<strong>收在<u>一处</u></strong> ——
 * 否则它会散落在适配器的 SQL 拼接里，而「加一个指标要改几处」就没人知道了。
 *
 * <h2>⚠️ 三个 jsonb 列的<u>元素字段名</u>已逐字核对过</h2>
 * <p>不是推断 —— 取自 M10 的 {@code HostMetrics} 记录分量名：
 * <pre>
 * DiskUsage(String mount, Long totalKb, Long usedKb)
 * NetworkUsage(String iface, Long rxBytes, Long txBytes, Long rxPackets, Long txPackets)
 * DiskIo(String device, Long readBytes, Long writeBytes)
 * </pre>
 * ⚠️ 它们<strong>从未被任何测试断言过</strong>（{@code 01} §五 实验 2）——
 * M10 一旦改名，本模块的解析会<strong>静默返回空数组</strong>。
 * → <strong>本类 + 一条守卫测试</strong>就是那个缺口的落点。
 */
public final class MetricCatalog {

    /**
     * 采集列的<strong>形态</strong>。
     */
    public enum Storage {

        /** 标量列（一行一个值）。 */
        SCALAR,

        /**
         * jsonb <strong>数组</strong>列 —— 需要展开（{@code jsonb_array_elements}）
         * 并按 {@code dimension} 分组。
         */
        JSON_ARRAY
    }

    /**
     * 一个指标的<strong>数据来源</strong>。
     *
     * @param column       M10 的列名
     * @param storage      形态
     * @param jsonField    jsonb 元素里的字段名（{@link Storage#SCALAR} 时为 {@code null}）
     * @param dimensionKey jsonb 元素里作为 {@code dimension} 的字段名
     *                     （{@link Storage#SCALAR} 时为 {@code null}）
     */
    public record Source(String column, Storage storage, String jsonField, String dimensionKey) {

        /**
         * 构造并校验。
         *
         * @throws NullPointerException 列名或形态为空
         * @throws IllegalArgumentException 形态与 json 字段不匹配
         */
        public Source {
            Objects.requireNonNull(column, "列名不可为空");
            Objects.requireNonNull(storage, "形态不可为空");
            // ⚠️ 「标量却带 jsonField」是自相矛盾的来源描述 ——
            //    它会让适配器去展开一个不存在的数组（而 SQL 不报错，只返回空）。
            boolean jsonShaped = jsonField != null && dimensionKey != null;
            if ((storage == Storage.JSON_ARRAY) != jsonShaped) {
                throw new IllegalArgumentException(
                        "形态与 json 字段不自洽：storage=" + storage + ", jsonField=" + jsonField
                                + ", dimensionKey=" + dimensionKey);
            }
        }
    }

    /** ⚠️ 唯一映射表：每个 {@link MetricKind} <strong>恰好一条</strong>。 */
    private static final Map<MetricKind, Source> SOURCES = buildSources();

    private MetricCatalog() {
    }

    /**
     * 构造映射表，并<strong>当场校验「无遗漏」</strong>。
     *
     * <p>⚠️ 校验放在<strong>类初始化</strong>而不是测试里：新增一个
     * {@link MetricKind} 却忘了加来源时，<strong>任何</strong>用到本类的代码
     * 都会立刻失败 —— 而只写在测试里的话，一个没跑到该测试的构建会<strong>全绿</strong>。
     *
     * @return 不可变映射表
     */
    private static Map<MetricKind, Source> buildSources() {
        Map<MetricKind, Source> map = new EnumMap<>(MetricKind.class);
        // ── 标量 ────────────────────────────────────────────────
        map.put(MetricKind.CPU_USAGE, scalar("cpu_usage_pct"));
        map.put(MetricKind.LOAD_1, scalar("load1"));
        map.put(MetricKind.LOAD_5, scalar("load5"));
        map.put(MetricKind.LOAD_15, scalar("load15"));
        map.put(MetricKind.MEMORY_AVAILABLE, scalar("mem_available_kb"));
        map.put(MetricKind.SWAP_FREE, scalar("swap_free_kb"));
        map.put(MetricKind.TCP_CONNECTIONS, scalar("tcp_established"));
        map.put(MetricKind.PROCESS_COUNT, scalar("proc_total"));
        // ── jsonb 数组（按 dimension 分组）──────────────────────
        map.put(MetricKind.DISK_USED, jsonArray("disk_json", "usedKb", "mount"));
        map.put(MetricKind.DISK_IO_READ, jsonArray("disk_io_json", "readBytes", "device"));
        map.put(MetricKind.DISK_IO_WRITE, jsonArray("disk_io_json", "writeBytes", "device"));
        map.put(MetricKind.NETWORK_RX, jsonArray("net_json", "rxBytes", "iface"));
        map.put(MetricKind.NETWORK_TX, jsonArray("net_json", "txBytes", "iface"));
        map.put(MetricKind.NETWORK_RX_PACKETS, jsonArray("net_json", "rxPackets", "iface"));
        map.put(MetricKind.NETWORK_TX_PACKETS, jsonArray("net_json", "txPackets", "iface"));

        for (MetricKind kind : MetricKind.values()) {
            if (!map.containsKey(kind)) {
                throw new IllegalStateException("指标缺少来源映射（先扩 M10 的采集，再登记到这里）：" + kind);
            }
        }
        return Collections.unmodifiableMap(map);
    }

    /**
     * 构造一个标量来源。
     *
     * @param column 列名
     * @return 来源
     */
    private static Source scalar(String column) {
        return new Source(column, Storage.SCALAR, null, null);
    }

    /**
     * 构造一个 jsonb 数组来源。
     *
     * @param column       列名
     * @param jsonField    元素里的值字段
     * @param dimensionKey 元素里作为 dimension 的字段
     * @return 来源
     */
    private static Source jsonArray(String column, String jsonField, String dimensionKey) {
        return new Source(column, Storage.JSON_ARRAY, jsonField, dimensionKey);
    }

    /**
     * 取某个指标的来源。
     *
     * @param kind 指标
     * @return 来源（<strong>不可能为 {@code null}</strong> —— 见 {@link #buildSources()}）
     */
    public static Source sourceOf(MetricKind kind) {
        Source source = SOURCES.get(Objects.requireNonNull(kind, "指标不可为空"));
        if (source == null) {
            // 理论上到不了（类初始化已校验），但留着它以免将来有人绕过初始化校验。
            throw new IllegalStateException("指标缺少来源映射：" + kind);
        }
        return source;
    }

    /**
     * 全部映射（只读，供守卫测试逐条对照）。
     *
     * @return 不可变映射
     */
    public static Map<MetricKind, Source> sources() {
        return SOURCES;
    }
}
