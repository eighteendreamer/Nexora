package com.nexora.server.adapter.output.transport;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 把一条复合 {@code sh} 脚本的输出解析成 {@link HostMetrics}。
 *
 * <h2>⚠️ 纯函数，可独立测试</h2>
 * <p>它<strong>不碰网络</strong> —— 输入是字符串，输出是指标。
 * 因此可以用<strong>固定的样本</strong>逐条断言（{@code 09-test-plan.md} §3.7 用例 188–190）。
 *
 * <h2>⚠️ 为什么读 {@code /proc/*} 而不是 {@code top} / {@code free}</h2>
 * <ul>
 *   <li>{@code /proc} 是<strong>内核的原始接口</strong>，格式稳定；</li>
 *   <li>{@code top} / {@code free} 的输出格式<strong>随发行版与版本变化</strong>
 *       （{@code free} 的列名在 procps 3.3 前后就变过）——
 *       解析它们等于把「解析器」绑在几十个发行版版本上；</li>
 *   <li>{@code /proc/stat} 与 {@code /proc/net/dev} 给的是<strong>累计计数</strong>，
 *       两次采样可算<strong>速率</strong>（这是 M12 需要的）。</li>
 * </ul>
 *
 * <p>⚠️ {@code df} 与 {@code ss} 是例外（它们没有 {@code /proc} 等价物），
 * 因此脚本里<strong>显式用了稳定选项</strong>：{@code df -kP}（POSIX 格式、固定 1024 字节块）
 * 与 {@code ss -H -ltn}（去表头）。<strong>不带这些选项会让解析器依赖默认输出</strong>，
 * 而默认输出是随版本变的。
 *
 * <h2>⚠️ 采不到就是 {@code null}，不是 0</h2>
 * <p>任何一个分节解析失败时，对应的字段是 {@code null} ——
 * 而不是 0。理由见 {@link HostMetrics}。
 */
public final class HostMetricsParser {

    /** 分节标记的前缀（脚本里用 {@code echo "== name =="}）。 */
    private static final String SECTION_PREFIX = "== ";

    private HostMetricsParser() {
    }

    /**
     * 解析复合脚本的输出。
     *
     * @param output 脚本的 stdout
     * @return 指标（**采不到的字段为 {@code null}**）
     */
    public static HostMetrics parse(String output) {
        java.util.Map<String, List<String>> sections = splitSections(output);
        return new HostMetrics(
                Instant.now(),
                parseCpu(sections.get("cpu")),
                parseLoad(sections.get("loadavg"), 0),
                parseLoad(sections.get("loadavg"), 1),
                parseLoad(sections.get("loadavg"), 2),
                parseMemInfo(sections.get("meminfo"), "MemTotal"),
                parseMemInfo(sections.get("meminfo"), "MemAvailable"),
                parseMemInfo(sections.get("meminfo"), "SwapTotal"),
                parseMemInfo(sections.get("meminfo"), "SwapFree"),
                parseDisks(sections.get("disk")),
                parseNetworks(sections.get("net")),
                parseUptime(sections.get("uptime")),
                join(sections.get("os")),
                firstOf(sections.get("hostname")),
                parseIps(sections.get("ip")),
                parsePorts(sections.get("ports")));
    }

    /**
     * 按 {@code == name ==} 分节。
     *
     * @param output 脚本输出
     * @return 分节名 → 行列表
     */
    private static java.util.Map<String, List<String>> splitSections(String output) {
        java.util.Map<String, List<String>> sections = new java.util.LinkedHashMap<>();
        if (output == null) {
            return sections;
        }
        String current = null;
        for (String line : output.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(SECTION_PREFIX) && trimmed.endsWith(" ==")) {
                current = trimmed.substring(SECTION_PREFIX.length(), trimmed.length() - 3).trim();
                sections.computeIfAbsent(current, k -> new ArrayList<>());
                continue;
            }
            if (current != null && !trimmed.isEmpty()) {
                sections.get(current).add(trimmed);
            }
        }
        return sections;
    }

    /**
     * 解析 {@code /proc/stat} 的 {@code cpu} 行 → 使用率。
     *
     * <p>格式：{@code cpu user nice system idle iowait irq softirq steal ...}（累计 jiffies）。
     *
     * @param lines 行
     * @return 使用率（%），解析不了时为 {@code null}
     */
    private static BigDecimal parseCpu(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        String[] parts = lines.get(0).split("\\s+");
        if (parts.length < 5) {
            return null;
        }
        try {
            long total = 0L;
            long idle = 0L;
            for (int i = 1; i < parts.length; i++) {
                long value = Long.parseLong(parts[i]);
                total += value;
                // idle(4) 与 iowait(5) 都算「空闲」
                if (i == 4 || i == 5) {
                    idle += value;
                }
            }
            if (total <= 0L) {
                return null;
            }
            BigDecimal busy = BigDecimal.valueOf(total - idle);
            return busy.multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 解析 {@code /proc/loadavg} 的第 n 个值。
     *
     * @param lines 行
     * @param index 下标（0=1min，1=5min，2=15min）
     * @return 负载，解析不了时为 {@code null}
     */
    private static BigDecimal parseLoad(List<String> lines, int index) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        String[] parts = lines.get(0).split("\\s+");
        if (parts.length <= index) {
            return null;
        }
        try {
            return new BigDecimal(parts[index]);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 解析 {@code /proc/meminfo} 的某一项（单位 kB）。
     *
     * @param lines 行
     * @param key   键名（如 {@code MemTotal}）
     * @return 值（KB），解析不了时为 {@code null}
     */
    private static Long parseMemInfo(List<String> lines, String key) {
        if (lines == null) {
            return null;
        }
        for (String line : lines) {
            if (line.startsWith(key + ":")) {
                String[] parts = line.substring(key.length() + 1).trim().split("\\s+");
                if (parts.length == 0) {
                    return null;
                }
                try {
                    return Long.parseLong(parts[0]);
                } catch (NumberFormatException ex) {
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * 解析 {@code df -kP} 的输出。
     *
     * <p>格式：{@code Filesystem 1024-blocks Used Available Capacity Mounted on}
     *
     * @param lines 行（**第一行是表头，跳过**）
     * @return 磁盘列表
     */
    private static List<HostMetrics.DiskUsage> parseDisks(List<String> lines) {
        List<HostMetrics.DiskUsage> disks = new ArrayList<>();
        if (lines == null) {
            return disks;
        }
        for (int i = 1; i < lines.size(); i++) {
            String[] parts = lines.get(i).split("\\s+");
            if (parts.length < 6) {
                continue;
            }
            try {
                // 挂载点可能含空格，因此从第 6 列起拼回来
                StringBuilder mount = new StringBuilder(parts[5]);
                for (int j = 6; j < parts.length; j++) {
                    mount.append(' ').append(parts[j]);
                }
                disks.add(new HostMetrics.DiskUsage(
                        mount.toString(), Long.parseLong(parts[1]), Long.parseLong(parts[2])));
            } catch (NumberFormatException ex) {
                // 单行解析失败不影响其它行
                continue;
            }
        }
        return disks;
    }

    /**
     * 解析 {@code /proc/net/dev} 的输出。
     *
     * <p>格式：{@code iface: rx_bytes rx_packets ... tx_bytes ...}（累计）
     *
     * @param lines 行（**前两行是表头，跳过**）
     * @return 网卡列表
     */
    private static List<HostMetrics.NetworkUsage> parseNetworks(List<String> lines) {
        List<HostMetrics.NetworkUsage> networks = new ArrayList<>();
        if (lines == null) {
            return networks;
        }
        for (String line : lines) {
            int colon = line.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String iface = line.substring(0, colon).trim();
            String[] parts = line.substring(colon + 1).trim().split("\\s+");
            // 接收在 [0]，发送在 [8]
            if (parts.length < 9) {
                continue;
            }
            try {
                networks.add(new HostMetrics.NetworkUsage(
                        iface, Long.parseLong(parts[0]), Long.parseLong(parts[8])));
            } catch (NumberFormatException ex) {
                continue;
            }
        }
        return networks;
    }

    /**
     * 解析 {@code /proc/uptime}（第一列是秒）。
     *
     * @param lines 行
     * @return 秒，解析不了时为 {@code null}
     */
    private static Long parseUptime(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        String[] parts = lines.get(0).split("\\s+");
        if (parts.length == 0) {
            return null;
        }
        try {
            return (long) Double.parseDouble(parts[0]);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 解析 {@code ip -o -4 addr} 的输出（{@code iface inet addr/prefix ...}）。
     *
     * @param lines 行
     * @return IP 列表
     */
    private static List<String> parseIps(List<String> lines) {
        List<String> ips = new ArrayList<>();
        if (lines == null) {
            return ips;
        }
        for (String line : lines) {
            String[] parts = line.split("\\s+");
            // 脚本用 awk 输出了「iface addr/prefix」两列，取第二列
            if (parts.length >= 2) {
                ips.add(parts[1]);
            }
        }
        return ips;
    }

    /**
     * 解析 {@code ss -H -ltn} 的输出（{@code tcp LISTEN 0 128 0.0.0.0:22 ...}）。
     *
     * @param lines 行
     * @return 端口列表
     */
    private static List<HostMetrics.ListenPort> parsePorts(List<String> lines) {
        List<HostMetrics.ListenPort> ports = new ArrayList<>();
        if (lines == null) {
            return ports;
        }
        for (String line : lines) {
            String[] parts = line.split("\\s+");
            if (parts.length < 4) {
                continue;
            }
            // 本地地址在倒数第二列（含 host:port）
            String local = parts[parts.length - 2];
            int colon = local.lastIndexOf(':');
            if (colon <= 0) {
                continue;
            }
            try {
                ports.add(new HostMetrics.ListenPort(
                        Integer.parseInt(local.substring(colon + 1)),
                        parts[0].toLowerCase(java.util.Locale.ROOT),
                        local.substring(0, colon)));
            } catch (NumberFormatException ex) {
                continue;
            }
        }
        return ports;
    }

    /**
     * 取第一行。
     *
     * @param lines 行
     * @return 第一行，无内容时为 {@code null}
     */
    private static String firstOf(List<String> lines) {
        return (lines == null || lines.isEmpty()) ? null : lines.get(0);
    }

    /**
     * 把多行拼成一个串（OS 信息用）。
     *
     * @param lines 行
     * @return 拼接结果，无内容时为 {@code null}
     */
    private static String join(List<String> lines) {
        return (lines == null || lines.isEmpty()) ? null : String.join("\n", lines);
    }
}
