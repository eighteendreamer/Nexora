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

    /** {@code /proc/diskstats} 的扇区大小（按惯例 512 字节，与物理扇区无关）。 */
    private static final long SECTOR_BYTES = 512L;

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
                parseDiskIo(sections.get("diskstats")),
                parseNetworks(sections.get("net")),
                parseUptime(sections.get("uptime")),
                parseTcpEstablished(sections.get("tcp")),
                parseProcCount(sections.get("loadavg"), true),
                parseProcCount(sections.get("loadavg"), false),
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
     * <p>格式：{@code iface: rx_bytes rx_packets ... tx_bytes tx_packets ...}（累计）
     *
     * <p>⚠️ <strong>包数与字节在同一行</strong> —— 它俩一起解析，不需要额外的采集命令。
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
                        iface,
                        Long.parseLong(parts[0]),
                        Long.parseLong(parts[8]),
                        Long.parseLong(parts[1]),
                        Long.parseLong(parts[9])));
            } catch (NumberFormatException ex) {
                continue;
            }
        }
        return networks;
    }

    /**
     * 解析 {@code /proc/diskstats} 的<strong>累计 IO 计数</strong>。
     *
     * <p>格式（<strong>已实测</strong>，20 列）：{@code major minor name reads merged
     * sectors_read ms_read writes merged sectors_written ...}
     * —— 即 <strong>设备名在 {@code [2]}、读扇区在 {@code [5]}、写扇区在 {@code [9]}</strong>。
     *
     * <p>⚠️ <strong>扇区 × 512 = 字节</strong>：{@code /proc/diskstats} 的扇区单位
     * 按惯例是 512 字节（与设备的物理扇区大小无关）。
     *
     * <p>⚠️ 过滤掉 {@code ram*} / {@code loop*} —— 它们不是真实磁盘
     * （脚本里已用 {@code grep -vE ' (ram|loop)'} 过滤，这里是第二道）。
     *
     * @param lines 行
     * @return 设备 IO 列表
     */
    private static List<HostMetrics.DiskIo> parseDiskIo(List<String> lines) {
        List<HostMetrics.DiskIo> devices = new ArrayList<>();
        if (lines == null) {
            return devices;
        }
        for (String line : lines) {
            String[] parts = line.split("\\s+");
            if (parts.length < 10) {
                continue;
            }
            String device = parts[2];
            if (device.startsWith("ram") || device.startsWith("loop")) {
                continue;
            }
            try {
                devices.add(new HostMetrics.DiskIo(
                        device,
                        Long.parseLong(parts[5]) * SECTOR_BYTES,
                        Long.parseLong(parts[9]) * SECTOR_BYTES));
            } catch (NumberFormatException ex) {
                // 单行解析失败不影响其它行
                continue;
            }
        }
        return devices;
    }

    /**
     * 解析「已建立的 TCP 连接数」（脚本用 {@code ss -H -tn | grep -c ESTAB}
     * 或 {@code netstat -tn | grep -c ESTABLISHED} 得到的一个数）。
     *
     * <p>⚠️⚠️ <strong>脚本在两种工具都缺失时<u>不输出任何行</u></strong> ——
     * 于是这里返回 {@code null}（「采不到」），而<strong>不是 0</strong>。
     * 见 {@link HostMetrics} 的类注释：写 0 会让「没采到」与「真的没有连接」不可区分。
     *
     * @param lines 行
     * @return 连接数，解析不了时为 {@code null}
     */
    private static Integer parseTcpEstablished(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(lines.get(0).split("\\s+")[0]);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ex) {
            return null;
        }
    }

    /**
     * 解析 {@code /proc/loadavg} 第 4 字段的「{@code running/total}」。
     *
     * <p>格式（<strong>已实测</strong>）：{@code 0.16 0.27 0.22 1/1420 23341}
     * —— 第 4 字段 {@code 1/1420} 是「<strong>运行中 / 总数</strong>」。
     * ⚠️ <strong>它已经在采集了</strong>（前三个字段是 load1/5/15），
     * 因此进程数<strong>不需要额外的采集命令</strong>。
     *
     * @param lines 行
     * @param running {@code true} 取分子（运行中），{@code false} 取分母（总数）
     * @return 进程数，解析不了时为 {@code null}
     */
    private static Integer parseProcCount(List<String> lines, boolean running) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }
        String[] parts = lines.get(0).split("\\s+");
        if (parts.length < 4) {
            return null;
        }
        int slash = parts[3].indexOf('/');
        if (slash <= 0) {
            return null;
        }
        try {
            return Integer.parseInt(
                    running ? parts[3].substring(0, slash) : parts[3].substring(slash + 1));
        } catch (NumberFormatException ex) {
            return null;
        }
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
     * 解析 {@code ss -H -ltnp} 的输出（{@code tcp LISTEN 0 128 0.0.0.0:22 0.0.0.0:* users:(("sshd",pid=1,fd=3))}）。
     *
     * <p>⚠️ <strong>{@code -p} 与 {@code users:} 段（2026-10-25 补）</strong>：
     * 契约 {@code 04} §2.9 承诺了 {@code processName}，而此前采集命令是
     * {@code ss -H -ltn}（<strong>不带 {@code -p}</strong>）⇒ 该字段<strong>永远是 null</strong>。
     * <p>格式一手核对自 {@code iproute2/misc/ss.c}：
     * {@code ("%s",pid=%d,%sfd=%d)} ⇒ 进程名在 {@code users:(} 之后<strong>第一个双引号里</strong>。
     * <p>⚠️ <strong>解析不到时留 {@code null}</strong>：非 root 采集时部分 socket
     * <strong>没有 {@code users:} 段</strong>（那是正常情况，不是错误）；
     * 且 {@code netstat -ltn} 兜底路径<strong>也没有</strong>该段 ⇒ 一律容忍缺失。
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
            // ⚠️⚠️ **不能取「倒数第二列」**（2026-10-25 实测踩到）：
            //    `ss -H -ltn`（不带 -p）的列是 `proto state recv-q send-q local peer`，
            //    加上 `-p` 后**尾部多出 `users:((...))`** ⇒ 本地地址**不再是倒数第二列**，
            //    按「倒数第二」取会拿到 `0.0.0.0:*`（peer）→ 端口解析失败 → **整行被丢**。
            //    实测现场：带 `users:` 的两行被丢、只剩没有该段的那一行。
            //    ⇒ 改为**从第 5 列起找第一个能解析成 `host:port` 的列**（跳过 proto/state/q/q）。
            String local = null;
            for (int index = 3; index < parts.length; index++) {
                String candidate = parts[index];
                int separator = candidate.lastIndexOf(':');
                if (separator <= 0) {
                    // 没有冒号（`users:((...))` 之类的尾部段）→ 不是地址
                    continue;
                }
                String portText = candidate.substring(separator + 1);
                if (portText.isEmpty() || !portText.chars().allMatch(Character::isDigit)) {
                    // 端口必须是纯数字（`0.0.0.0:*` 的 `*` 会被排除）
                    continue;
                }
                local = candidate;
                break;
            }
            if (local == null) {
                continue;
            }
            // ⚠️⚠️ 协议必须**归一成 tcp / udp**，不能直接用第一列：
            //    ① `netstat -ltnp` 有 IPv6 监听时第一列是 **`tcp6` / `udp6`**；
            //    ② `ss -H -ltn` **根本没有 proto 列**，第一列是状态 `LISTEN`；
            //    ③ 两者都有表头行（netstat 没有 `-H`）。
            //    库层 `ck_server_port_protocol` 只允许 `tcp` / `udp` ——
            //    实测（2026-11-03）`tcp6` 直接**违反 CHECK**，异常把**整轮心跳**打断，
            //    服务器永远 OFFLINE、指标表只有零星几行。
            String protocol = protocolOf(parts);
            if (protocol == null) {
                // 表头 / 非 tcp-udp 协议（raw、sctp…）：不写库，避免污染端口表
                continue;
            }
            int colon = local.lastIndexOf(':');
            try {
                ports.add(new HostMetrics.ListenPort(
                        Integer.parseInt(local.substring(colon + 1)),
                        protocol,
                        local.substring(0, colon),
                        processNameOf(line)));
            } catch (NumberFormatException ex) {
                continue;
            }
        }
        return ports;
    }

    /**
     * 从一行的开头判断协议，并**归一成库层允许的两个值**。
     *
     * <p>三种输入形态都要处理：
     *
     * <ul>
     *   <li>{@code tcp} / {@code tcp6} / {@code tcp4} ⇒ {@code tcp}</li>
     *   <li>{@code udp} / {@code udp6} / {@code udp4} ⇒ {@code udp}</li>
     *   <li>{@code LISTEN} / {@code UNCONN}（<b>{@code ss -H} 没有 proto 列</b>）⇒
     *       按脚本语义定 {@code tcp}（采集命令固定 {@code -lt}）</li>
     * </ul>
     *
     * <p>其余（表头 {@code Active} / {@code Proto}、{@code raw}、{@code sctp}…）返回
     * {@code null} —— <b>跳过比写脏数据好</b>：库层 CHECK 会拒绝，而拒绝的后果是
     * <b>整轮采集中断</b>，代价远大于「少采到几个端口」。
     *
     * @param parts 按空白切开的列
     * @return 归一后的协议，或 {@code null}（该行不该被当作监听端口）
     */
    private static String protocolOf(String[] parts) {
        String first = parts[0].toLowerCase(java.util.Locale.ROOT);
        if (first.startsWith("tcp")) {
            return "tcp";
        }
        if (first.startsWith("udp")) {
            return "udp";
        }
        // `ss -H -ltn` 的第一列是状态；脚本固定 `-lt`（TCP listen）
        if (parts.length > 1 && "listen".equalsIgnoreCase(parts[1])) {
            return "tcp";
        }
        return null;
    }

    /**
     * 从 {@code ss -p} 的一行里取出进程名（取不到返回 {@code null}）。
     *
     * <p>行形如：{@code tcp LISTEN 0 128 0.0.0.0:22 0.0.0.0:* users:(("sshd",pid=1,fd=3))}。
     * 进程名是 {@code users:(} 之后的<strong>第一个双引号对</strong>里的内容。
     *
     * <p>⚠️ <strong>用「找引号对」而不是「按列切」</strong>：进程名可能含空格/括号
     * （如 {@code ("my app",pid=...) }），按列切会切碎。
     * <p>⚠️ <strong>容忍缺失</strong>：没有 {@code users:} 段（非 root、或 {@code netstat} 兜底）
     * 时返回 {@code null} —— 那是正常情况。{@code users:} 段里可能有多个进程
     * （同一个 socket 被 fork 共享），<strong>取第一个</strong>（契约示例给的是单值）。
     *
     * @param line 一行 {@code ss} / {@code netstat} 输出
     * @return 进程名；取不到时 {@code null}
     */
    private static String processNameOf(String line) {
        int usersAt = line.indexOf("users:(");
        if (usersAt < 0) {
            return null;
        }
        int openQuote = line.indexOf('"', usersAt);
        if (openQuote < 0) {
            return null;
        }
        int closeQuote = line.indexOf('"', openQuote + 1);
        if (closeQuote < 0 || closeQuote == openQuote + 1) {
            return null;
        }
        return line.substring(openQuote + 1, closeQuote);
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
