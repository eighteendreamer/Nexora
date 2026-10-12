package com.nexora.monitor.adapter.output.container;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * cAdvisor {@code /metrics} 的<strong>最小解析器</strong>（Prometheus 文本暴露格式）。
 *
 * <h2>⚠️ 只解析「本模块要用的 8 个指标族」，其余一律跳过</h2>
 * <p>cAdvisor 会输出上百个指标族（{@code docs/storage/prometheus.md}），
 * 而 {@code §22} 的容器监控只要 5 项 → 本解析器<strong>不建通用模型</strong>，
 * 只认这 8 个族：
 * <table border="1">
 *   <caption>指标族与取法</caption>
 *   <tr><th>族</th><th>类型</th><th>取法</th></tr>
 *   <tr><td>{@code container_cpu_usage_seconds_total}</td><td>计数器</td><td>求和（通常单序列）</td></tr>
 *   <tr><td>{@code container_network_receive_bytes_total} / {@code _transmit_}</td>
 *       <td>计数器</td><td>⚠️ <strong>按接口求和</strong>（每网卡一条序列）</td></tr>
 *   <tr><td>{@code container_fs_reads_bytes_total} / {@code _writes_}</td>
 *       <td>计数器</td><td>⚠️ <strong>按设备求和</strong>（每 device 一条序列）</td></tr>
 *   <tr><td>{@code container_memory_usage_bytes}</td><td>仪表</td><td>直接取</td></tr>
 *   <tr><td>{@code container_spec_memory_limit_bytes}</td><td>仪表</td><td>直接取（无上限时是 int64 上限 → 归 {@code null}）</td></tr>
 * </table>
 *
 * <h2>⚠️ 容器身份与过滤（实测口径，2026-10-12 依 cAdvisor master 源码核实）</h2>
 * <ul>
 *   <li><strong>过滤</strong>：只保留带非空 {@code image} 标签的序列 ——
 *       机器根 cgroup（{@code id="/"}）与系统 slice 没有该标签，
 *       而 <strong>Docker 容器都有</strong>（{@code Config.Image}）；</li>
 *   <li><strong>键</strong>：优先 {@code name} 标签（= Docker 容器名，
 *       Prometheus 官方指南逐字确认），退化用 {@code id} 标签；</li>
 *   <li><strong>容器 id</strong>：从 {@code id} 标签（= cgroup 名）里提取
 *       <strong>64 位十六进制</strong> —— 与 cAdvisor 自己的
 *       {@code ContainerNameToId} 同一手法；提取不到为 {@code null}；</li>
 *   <li><strong>重启次数</strong>：⚠️ cAdvisor <strong>没有</strong>{@code container_restart_count}
 *       指标（issue #3584：它已被移除）—— 重启次数是
 *       <strong>{@code container_label_restartcount} 标签</strong>，
 *       且<strong>仅在 &gt; 0 时输出</strong>（{@code docker/handler.go}）→
 *       <strong>缺标签 = 0 次</strong>（真实值，不是「未知」）。</li>
 * </ul>
 *
 * <h2>⚠️ 解析器的边界（坏输入不炸，但也不假装懂）</h2>
 * <p>单行解析失败<strong>跳过该行</strong>（Prometheus 文本没有严格 schema，
 * 跳过是唯一安全的降级）；{@code NaN} / {@code ±Inf} 的样本<strong>跳过</strong>
 * （它们无法参与差分）。⚠️ 本类<strong>不</strong>判断「这是不是 cAdvisor」——
 * 那是 {@link HttpContainerMetricAdapter} 用 {@link Scrape#sawCadvisorFamily} 做的。
 *
 * <h2>⚠️ 它不是领域概念</h2>
 * <p>包内可见（{@code package-private}）：只有本包的适配器与它的测试用它。
 * 对外出口是 {@code ContainerMetric}（领域形状）。
 */
final class PrometheusTextParser {

    /** 计数器族（同一容器的多条序列<strong>求和</strong>：多网卡 / 多设备）。 */
    private static final List<String> COUNTER_FAMILIES = List.of(
            "container_cpu_usage_seconds_total",
            "container_network_receive_bytes_total",
            "container_network_transmit_bytes_total",
            "container_fs_reads_bytes_total",
            "container_fs_writes_bytes_total");

    /** 内存使用（仪表）。 */
    static final String MEMORY_USAGE = "container_memory_usage_bytes";

    /** 内存上限（仪表；无上限时 cAdvisor 输出 int64 上限附近的哨兵值）。 */
    static final String MEMORY_LIMIT = "container_spec_memory_limit_bytes";

    /** 重启次数标签（⚠️ 仅 > 0 时存在，缺 = 0）。 */
    private static final String RESTART_COUNT_LABEL = "container_label_restartcount";

    /** 从 cgroup 名里提取 64 位十六进制容器 id（与 cAdvisor 的 `ContainerNameToId` 同一手法）。 */
    private static final Pattern CONTAINER_ID_HEX = Pattern.compile("[0-9a-f]{64}");

    /** 内存上限的哨兵：超过此值视为「未设上限」（cgroup 用 int64 上限表示 unlimited）。 */
    private static final long UNLIMITED_MEMORY_THRESHOLD = Long.MAX_VALUE / 4;

    private PrometheusTextParser() {
    }

    /**
     * 解析一份 {@code /metrics} 文本。
     *
     * @param text 响应体
     * @return 按容器键聚合的序列 + 「是否看到 cAdvisor 的指标族」
     */
    static Scrape parse(String text) {
        Map<String, Series> byKey = new LinkedHashMap<>();
        boolean sawCadvisorFamily = false;
        for (String rawLine : text.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.charAt(0) == '#') {
                continue;
            }
            if (line.startsWith("container_") || line.startsWith("machine_")) {
                sawCadvisorFamily = true;
            }
            int brace = line.indexOf('{');
            String family = brace < 0 ? firstToken(line) : line.substring(0, brace).trim();
            boolean interested = COUNTER_FAMILIES.contains(family)
                    || MEMORY_USAGE.equals(family)
                    || MEMORY_LIMIT.equals(family);
            if (!interested) {
                continue;
            }
            int labelsEnd = brace < 0 ? -1 : findClosingBrace(line, brace);
            if (brace >= 0 && labelsEnd < 0) {
                continue;
            }
            Map<String, String> labels =
                    brace < 0 ? Map.of() : parseLabels(line.substring(brace + 1, labelsEnd));
            String rest = labelsEnd < 0 ? line.substring(family.length()).trim()
                    : line.substring(labelsEnd + 1).trim();
            Double value = parseValue(firstToken(rest));
            if (value == null) {
                continue;
            }
            String image = labels.get("image");
            if (image == null || image.isEmpty()) {
                // 机器根 cgroup / 系统 slice：不是容器的指标。
                continue;
            }
            String name = labels.get("name");
            String cgroupId = labels.getOrDefault("id", "");
            String key = name != null && !name.isEmpty() ? name : cgroupId;
            Series series = byKey.computeIfAbsent(key, ignored -> new Series(key));
            series.image = image;
            if (series.containerId == null && !cgroupId.isEmpty()) {
                Matcher matcher = CONTAINER_ID_HEX.matcher(cgroupId);
                if (matcher.find()) {
                    series.containerId = matcher.group();
                }
            }
            String restarts = labels.get(RESTART_COUNT_LABEL);
            if (restarts != null) {
                try {
                    series.restartCount = Integer.parseInt(restarts.trim());
                } catch (NumberFormatException ignored) {
                    // 标签值不是整数 → 当作缺标签（0 次）；坏输入不炸。
                }
            }
            if (COUNTER_FAMILIES.contains(family)) {
                series.counters.merge(family, value, Double::sum);
            } else if (MEMORY_USAGE.equals(family)) {
                series.memoryUsedBytes = value;
            } else if (MEMORY_LIMIT.equals(family)) {
                series.memoryLimitBytes = value;
            }
        }
        return new Scrape(byKey, sawCadvisorFamily);
    }

    /** 取行首的第一个空白分隔 token。 */
    private static String firstToken(String text) {
        int space = indexOfWhitespace(text);
        return space < 0 ? text : text.substring(0, space);
    }

    /** 找第一个空白字符位置。 */
    private static int indexOfWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 找与 {@code open} 处 {@code &#123;} 配对的 {@code &#125;}<strong>（跳过引号内的符号）</strong>。
     *
     * @param line 行
     * @param open 左花括号下标
     * @return 右花括号下标；不配对时 {@code -1}
     */
    private static int findClosingBrace(String line, int open) {
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = open + 1; i < line.length(); i++) {
            char c = line.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == '}' && !inQuotes) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 解析标签段（{@code k="v",k2="v2"}），处理转义（{@code \\} / {@code \"} / {@code \n}）。
     *
     * @param content 花括号内的内容
     * @return 标签表（保序）
     */
    private static Map<String, String> parseLabels(String content) {
        Map<String, String> labels = new LinkedHashMap<>();
        int i = 0;
        int n = content.length();
        while (i < n) {
            int eq = content.indexOf('=', i);
            if (eq < 0) {
                break;
            }
            String key = content.substring(i, eq).trim();
            int quote = content.indexOf('"', eq + 1);
            if (quote < 0) {
                break;
            }
            StringBuilder value = new StringBuilder();
            int j = quote + 1;
            boolean closed = false;
            while (j < n) {
                char c = content.charAt(j);
                if (c == '\\' && j + 1 < n) {
                    char next = content.charAt(j + 1);
                    switch (next) {
                        case 'n' -> value.append('\n');
                        case '\\' -> value.append('\\');
                        case '"' -> value.append('"');
                        default -> value.append(next);
                    }
                    j += 2;
                } else if (c == '"') {
                    closed = true;
                    break;
                } else {
                    value.append(c);
                    j++;
                }
            }
            if (!closed) {
                break;
            }
            labels.put(key, value.toString());
            i = j + 1;
            int comma = content.indexOf(',', i);
            if (comma < 0) {
                break;
            }
            i = comma + 1;
        }
        return labels;
    }

    /**
     * 解析一个样本值（Prometheus 文本里的浮点）。
     *
     * @param token 值 token
     * @return 值；{@code NaN} / {@code ±Inf} / 无法解析时返回 {@code null}（跳过该样本）
     */
    private static Double parseValue(String token) {
        if (token.isEmpty() || token.equals("NaN") || token.startsWith("Inf")
                || token.startsWith("+Inf") || token.startsWith("-Inf")) {
            return null;
        }
        try {
            return Double.parseDouble(token);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 一份解析结果。
     *
     * @param containers        容器键 → 该容器的原始读数（升序按出现顺序）
     * @param sawCadvisorFamily ⚠️ 文本里是否出现过 <strong>{@code container_*} / {@code machine_*}</strong>
     *                          指标族 —— 用来区分「cAdvisor 说没有容器」与
     *                          「这个端点根本不是 cAdvisor」
     */
    record Scrape(Map<String, Series> containers, boolean sawCadvisorFamily) {
    }

    /**
     * 一个容器的<strong>原始读数</strong>（未做差分；差分在适配器里）。
     *
     * <p>⚠️ 计数器以 <strong>族名 → 累计值</strong> 保存，缺族时查表得 {@code NaN}
     * （{@code NaN} ∈ 任何算术运算都是 {@code NaN} → 差分结果自然为 {@code NaN}，
     * 由适配器映射成 {@code null}）。
     */
    static final class Series {

        private final String key;

        private String containerId;

        private String image;

        private int restartCount;

        private final Map<String, Double> counters = new HashMap<>();

        private Double memoryUsedBytes;

        private Double memoryLimitBytes;

        Series(String key) {
            this.key = key;
        }

        String key() {
            return key;
        }

        String containerId() {
            return containerId;
        }

        String image() {
            return image;
        }

        int restartCount() {
            return restartCount;
        }

        /**
         * 取某个计数器族的累计值。
         *
         * @param family 族名
         * @return 累计值；缺该族时为 {@code NaN}
         */
        double counter(String family) {
            return counters.getOrDefault(family, Double.NaN);
        }

        /** 内存使用量（字节）；缺时为 {@code null}。 */
        Long memoryUsedBytes() {
            return memoryUsedBytes == null ? null : (long) memoryUsedBytes.doubleValue();
        }

        /**
         * 内存上限；缺或为「无上限哨兵」时为 {@code null}。
         *
         * @return 上限字节数
         */
        Long memoryLimitBytes() {
            if (memoryLimitBytes == null) {
                return null;
            }
            double value = memoryLimitBytes;
            return value <= 0 || value >= UNLIMITED_MEMORY_THRESHOLD ? null : (long) value;
        }
    }
}
