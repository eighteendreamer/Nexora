package com.nexora.server.adapter.output.transport;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link HostMetricsParser} 的单元测试（{@code 09-test-plan.md} §3.7 用例 188–190）。
 *
 * <p>样本取自<strong>真实的 Linux 输出格式</strong>（不是编的）——
 * 这一点很重要：解析器的价值<strong>全部</strong>在于「它能不能读懂真实输出」，
 * 而用一个自己编的格式去测，只能证明「它读得懂我编的格式」。
 */
class HostMetricsParserTest {

    /** 一份完整的样本（格式照抄真实 Linux 输出）。 */
    private static final String SAMPLE = String.join("\n",
            "== os ==",
            "NAME=\"Ubuntu\"",
            "VERSION_ID=\"24.04\"",
            "== uname ==",
            "Linux 6.8.0-45-generic x86_64",
            "== uptime ==",
            "123456.78 987654.32",
            "== loadavg ==",
            "0.42 0.38 0.31 1/234 5678",
            "== meminfo ==",
            "MemTotal:        8192000 kB",
            "MemAvailable:    5242880 kB",
            "SwapTotal:       2097152 kB",
            "SwapFree:        2097152 kB",
            "== cpu ==",
            "cpu  1000 10 500 8000 200 0 50 0 0 0",
            "== disk ==",
            "Filesystem     1024-blocks     Used Available Capacity Mounted on",
            "/dev/sda1         41943040 12582912  27262976      32% /",
            "/dev/sdb1         20971520  1048576  18874368       6% /data",
            "== net ==",
            "Inter-|   Receive                                                |  Transmit",
            " face |bytes    packets errs drop fifo frame compressed multicast|bytes    packets errs drop fifo colls carrier compressed",
            "  eth0: 123456789  100000    0    0    0     0          0         0 98765432   90000    0    0    0     0       0          0",
            // ⚠️ 下面两节是本次（V1004）新增采集的 —— 样本同样取自**实测的真实输出**
            "== diskstats ==",
            "   8       0 sda 1291 447 424490 813 0 0 0 0 0 312 813 0 0 0 0 0 0",
            "   8      16 sdb 229 97 25842 124 0 0 0 0 0 64 124 0 0 0 0 0 0",
            "   1       0 ram0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0",
            "== tcp ==",
            "37",
            "== hostname ==",
            "prod-web-01",
            "== ip ==",
            "eth0 10.0.0.11/24",
            "== ports ==",
            "tcp   LISTEN 0      128          0.0.0.0:22        0.0.0.0:*",
            "tcp   LISTEN 0      511          0.0.0.0:443       0.0.0.0:*");

    @Test
    @DisplayName("完整样本：每个分节都被解析出来")
    void 完整样本() {
        HostMetrics metrics = HostMetricsParser.parse(SAMPLE);

        assertThat(metrics.sampledAt()).isNotNull();
        // cpu: total = 1000+10+500+8000+200+0+50 = 9760, idle = 8000+200 = 8200
        //      busy = 1560 → 1560/9760*100 = 15.98
        assertThat(metrics.cpuUsagePct()).isEqualByComparingTo(new BigDecimal("15.98"));
        assertThat(metrics.load1()).isEqualByComparingTo(new BigDecimal("0.42"));
        assertThat(metrics.load5()).isEqualByComparingTo(new BigDecimal("0.38"));
        assertThat(metrics.load15()).isEqualByComparingTo(new BigDecimal("0.31"));
        assertThat(metrics.memTotalKb()).isEqualTo(8192000L);
        assertThat(metrics.memAvailableKb()).isEqualTo(5242880L);
        assertThat(metrics.swapTotalKb()).isEqualTo(2097152L);
        assertThat(metrics.swapFreeKb()).isEqualTo(2097152L);
        assertThat(metrics.uptimeSeconds()).isEqualTo(123456L);
        assertThat(metrics.hostname()).isEqualTo("prod-web-01");
        assertThat(metrics.osInfo()).contains("Ubuntu").contains("24.04");
        assertThat(metrics.ips()).containsExactly("10.0.0.11/24");

        assertThat(metrics.disks()).hasSize(2);
        assertThat(metrics.disks().get(0).mount()).isEqualTo("/");
        assertThat(metrics.disks().get(0).totalKb()).isEqualTo(41943040L);
        assertThat(metrics.disks().get(0).usedKb()).isEqualTo(12582912L);
        assertThat(metrics.disks().get(1).mount()).isEqualTo("/data");

        assertThat(metrics.networks()).hasSize(1);
        assertThat(metrics.networks().get(0).iface()).isEqualTo("eth0");
        assertThat(metrics.networks().get(0).rxBytes()).isEqualTo(123456789L);
        assertThat(metrics.networks().get(0).txBytes()).isEqualTo(98765432L);
        // ⚠️ 包数与字节在**同一行** —— 因此它不需要额外的采集命令（V1004）
        assertThat(metrics.networks().get(0).rxPackets()).isEqualTo(100000L);
        assertThat(metrics.networks().get(0).txPackets()).isEqualTo(90000L);

        // ── V1004 新增的四项（§22 的 IO / TCP / Process）────────────────
        // ⚠️ 扇区 × 512 = 字节；ram* 被过滤掉（它不是真实磁盘）
        assertThat(metrics.diskIo()).hasSize(2);
        assertThat(metrics.diskIo().get(0).device()).isEqualTo("sda");
        assertThat(metrics.diskIo().get(0).readBytes()).isEqualTo(424490L * 512);
        assertThat(metrics.diskIo().get(0).writeBytes()).isEqualTo(0L);
        assertThat(metrics.diskIo().get(1).device()).isEqualTo("sdb");
        assertThat(metrics.diskIo().get(1).readBytes()).isEqualTo(25842L * 512);

        assertThat(metrics.tcpEstablished()).isEqualTo(37);
        // ⚠️ 进程数取自 /proc/loadavg 的**第 4 字段** `1/234`（分子 / 分母）
        assertThat(metrics.procRunning()).isEqualTo(1);
        assertThat(metrics.procTotal()).isEqualTo(234);

        assertThat(metrics.ports()).hasSize(2);
        assertThat(metrics.ports().get(0).port()).isEqualTo(22);
        assertThat(metrics.ports().get(0).protocol()).isEqualTo("tcp");
        assertThat(metrics.ports().get(1).port()).isEqualTo(443);
    }

    @Test
    @DisplayName("⚠️ ss -p 的 users: 段 → processName；没有该段时留 null（不是空串）")
    void 端口进程名解析() {
        // ⚠️ 行的形状照 `ss -H -ltnp` 的真实输出（格式一手核对自 iproute2/misc/ss.c：
        //    `("%s",pid=%d,%sfd=%d)`）——**不要凭印象改这个样本**。
        String withP =
                String.join("\n",
                        "== ports ==",
                        "tcp   LISTEN 0      128          0.0.0.0:22        0.0.0.0:*    "
                                + "users:((\"sshd\",pid=1,fd=3))",
                        "tcp   LISTEN 0      511          0.0.0.0:443       0.0.0.0:*    "
                                + "users:((\"nginx\",pid=42,fd=6))",
                        // ⚠️ 非 root 采集时**部分 socket 没有 users: 段** —— 正常情况
                        "tcp   LISTEN 0      128          127.0.0.1:9000      0.0.0.0:*");

        HostMetrics metrics = HostMetricsParser.parse(withP);

        assertThat(metrics.ports()).hasSize(3);
        assertThat(metrics.ports().get(0).processName()).isEqualTo("sshd");
        assertThat(metrics.ports().get(1).processName()).isEqualTo("nginx");
        assertThat(metrics.ports().get(2).processName())
                .as("没有 users: 段时必须是 null（不是空串）—— netstat 兜底路径同理")
                .isNull();
        // 端口号本身不受影响（别把 -p 的解析写成「只认带 users: 的行」）
        assertThat(metrics.ports().get(2).port()).isEqualTo(9000);
    }

    @Test
    @DisplayName("⚠️ 进程名含空格/括号时不被切碎（用引号对而不是按列切）")
    void 进程名含空格() {
        String weird =
                String.join("\n",
                        "== ports ==",
                        "tcp   LISTEN 0      128          0.0.0.0:8080      0.0.0.0:*    "
                                + "users:((\"my app (v2)\",pid=7,fd=9))");

        HostMetrics metrics = HostMetricsParser.parse(weird);

        assertThat(metrics.ports()).hasSize(1);
        assertThat(metrics.ports().get(0).processName()).isEqualTo("my app (v2)");
    }

    @Test
    @DisplayName("⚠️⚠️ TCP 工具（ss / netstat）都缺失 → <u>null</u>，不是 0")
    void tcp工具缺失时是null() {
        // ⚠️⚠️ 脚本在两种工具都缺失时**不输出任何行** —— 于是这里必须是 null。
        //    若退化成 0，那么「这台机器没有 TCP 工具」与「一个连接都没有」
        //    在库里**不可区分**，而 M12 会把前者画成「连接数 0」。
        String withoutTcp = String.join("\n",
                "== loadavg ==",
                "0.42 0.38 0.31 1/234 5678");

        HostMetrics metrics = HostMetricsParser.parse(withoutTcp);

        assertThat(metrics.tcpEstablished()).isNull();
        // ⚠️ 反例：同一份样本里**有** loadavg → 进程数照常解析出来
        //    （证明「null」只影响缺的那个分节）
        assertThat(metrics.procTotal()).isEqualTo(234);
    }

    @Test
    @DisplayName("⚠️ diskstats 里的 ram* / loop* 被过滤（它们不是真实磁盘）")
    void 非真实设备被过滤() {
        String sample = String.join("\n",
                "== diskstats ==",
                "   1       0 ram0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0",
                "   7       0 loop0 1 0 8 0 0 0 0 0 0 0 0 0 0 0 0 0 0",
                "   8       0 sda 1 0 8 0 0 0 0 0 0 0 0 0 0 0 0 0 0");

        HostMetrics metrics = HostMetricsParser.parse(sample);

        assertThat(metrics.diskIo()).hasSize(1);
        assertThat(metrics.diskIo().get(0).device()).isEqualTo("sda");
    }

    @Test
    @DisplayName("⚠️ 空输出 / null → 所有字段为 null（**不是 0**）")
    void 空输出所有字段为null() {
        for (String input : new String[] {null, "", "   "}) {
            HostMetrics metrics = HostMetricsParser.parse(input);

            assertThat(metrics.cpuUsagePct())
                    .as("采不到必须是 null —— 0 会被 M12 画成「CPU 空闲」")
                    .isNull();
            assertThat(metrics.load1()).isNull();
            assertThat(metrics.memTotalKb()).isNull();
            assertThat(metrics.uptimeSeconds()).isNull();
            assertThat(metrics.hostname()).isNull();
            assertThat(metrics.osInfo()).isNull();
            assertThat(metrics.disks()).isEmpty();
            assertThat(metrics.networks()).isEmpty();
            assertThat(metrics.ports()).isEmpty();
        }
    }

    @Test
    @DisplayName("⚠️ 缺少某个分节时，只有它的字段为 null（其它仍解析）")
    void 缺分节只影响该分节() {
        // 去掉 cpu 与 meminfo 两节
        String partial = String.join("\n",
                "== loadavg ==",
                "1.00 2.00 3.00 1/100 999",
                "== hostname ==",
                "only-host");

        HostMetrics metrics = HostMetricsParser.parse(partial);

        assertThat(metrics.cpuUsagePct()).as("cpu 分节缺失").isNull();
        assertThat(metrics.memTotalKb()).as("meminfo 分节缺失").isNull();
        assertThat(metrics.load1()).as("其它分节仍解析").isEqualByComparingTo(new BigDecimal("1.00"));
        assertThat(metrics.hostname()).isEqualTo("only-host");
    }

    @Test
    @DisplayName("⚠️ 制表符分隔也能解析（这是 \\s 与「字面空格」的区别）")
    void 制表符也能解析() {
        // ⚠️ 第一版我把 Java 正则写成了 "\s+"（Java 15+ 的「空格字符」转义），
        //    那个正则**只匹配字面空格**，遇到制表符就断。
        //    本用例用制表符分隔，正是为了钉住这个区别。
        String tabbed = String.join("\n",
                "== loadavg ==",
                "0.50\t0.60\t0.70\t1/100\t999",
                "== cpu ==",
                "cpu\t100\t0\t50\t850\t0\t0\t0\t0\t0\t0");

        HostMetrics metrics = HostMetricsParser.parse(tabbed);

        assertThat(metrics.load1()).isEqualByComparingTo(new BigDecimal("0.50"));
        assertThat(metrics.load5()).isEqualByComparingTo(new BigDecimal("0.60"));
        assertThat(metrics.load15()).isEqualByComparingTo(new BigDecimal("0.70"));
        assertThat(metrics.cpuUsagePct()).as("1000 total, 850 idle → 15.00%")
                .isEqualByComparingTo(new BigDecimal("15.00"));
    }

    @Test
    @DisplayName("坏行被跳过，不影响同一分节的其它行")
    void 坏行被跳过() {
        String withBadRows = String.join("\n",
                "== disk ==",
                "Filesystem 1024-blocks Used Available Capacity Mounted on",
                "garbage line",
                "/dev/sda1 100 50 50 50% /",
                "another bad",
                "/dev/sdb1 200 100 100 50% /var");

        HostMetrics metrics = HostMetricsParser.parse(withBadRows);

        assertThat(metrics.disks()).hasSize(2);
        assertThat(metrics.disks().get(0).mount()).isEqualTo("/");
        assertThat(metrics.disks().get(1).mount()).isEqualTo("/var");
    }

    @Test
    @DisplayName("⚠️ 挂载点含空格时不被截断")
    void 挂载点含空格() {
        String sample = String.join("\n",
                "== disk ==",
                "Filesystem 1024-blocks Used Available Capacity Mounted on",
                "/dev/sda1 100 50 50 50% /mnt/my data");

        HostMetrics metrics = HostMetricsParser.parse(sample);

        assertThat(metrics.disks()).hasSize(1);
        assertThat(metrics.disks().get(0).mount()).isEqualTo("/mnt/my data");
    }
    @Test
    @DisplayName("⚠️ netstat 真实输出：tcp6 归一成 tcp，表头行不得成为端口")
    void netstat输出的协议归一化() {
        // ⚠️⚠️ 这份样本是**容器里 `netstat -ltnp` 的原样输出**（2026-11-03 实取）：
        //    ① 前两行是表头（netstat **没有 `-H`**，不像 ss 能去掉）；
        //    ② 有 IPv6 监听时第一列是 **`tcp6`**。
        //    而库层 `ck_server_port_protocol` 只允许 `tcp` / `udp` ——
        //    实测后果：心跳写端口行时**违反 CHECK**，异常中断**整轮采集**，
        //    服务器永远停在 OFFLINE、指标表只有零星几行。
        //
        // ⚠️ 既有夹具喂的是 `ss -H -ltn` 那种**带 proto 列的理想输出**，
        //    所以这条路径从来没被覆盖过 —— 又是一次「夹具为缺陷背书」。
        String sample = String.join("\n",
                "== ports ==",
                "Active Internet connections (only servers)",
                "Proto Recv-Q Send-Q Local Address           Foreign Address         State       PID/Program name",
                "tcp        0      0 0.0.0.0:5432            0.0.0.0:*               LISTEN      123/postgres",
                "tcp6       0      0 :::22                   :::*                    LISTEN      456/sshd");

        HostMetrics metrics = HostMetricsParser.parse(sample);

        assertThat(metrics.ports())
                .as("表头两行不得被解析成端口")
                .hasSize(2);
        assertThat(metrics.ports())
                .as("协议必须是 tcp/udp —— 库层 CHECK 只认这两个值")
                .extracting(HostMetrics.ListenPort::protocol)
                .containsOnly("tcp");
        assertThat(metrics.ports())
                .extracting(HostMetrics.ListenPort::port)
                .containsExactly(5432, 22);
    }

    @Test
    @DisplayName("udp6 也归一成 udp（不是只处理 tcp 的特例）")
    void udp6归一成udp() {
        String sample = String.join("\n",
                "== ports ==",
                "udp6       0      0 :::5353                 :::*                                789/avahi");

        HostMetrics metrics = HostMetricsParser.parse(sample);

        assertThat(metrics.ports()).hasSize(1);
        assertThat(metrics.ports().get(0).protocol()).isEqualTo("udp");
    }
}
