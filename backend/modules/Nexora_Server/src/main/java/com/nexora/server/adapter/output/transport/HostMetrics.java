package com.nexora.server.adapter.output.transport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 一次主机指标采集的结果（{@code 03-database-design.md} §3.6）。
 *
 * <h2>⚠️⚠️ <u>所有</u>数值字段都可为 {@code null} —— 「采不到」不是 0</h2>
 * <p>若采集失败写 0，那么「CPU 0%」与「没采到」在库里<strong>不可区分</strong> ——
 * 而 M12 画出来的曲线会把「没采到」画成「<strong>CPU 空闲</strong>」。
 *
 * <p><strong>判据</strong>（{@code 02-domain-model.md}）：
 * <em>「未知」与「否」是两个不同的答案。</em>
 *
 * <p>⚠️ 调用方（心跳任务）<strong>不得把 {@code null} 转成 0</strong> ——
 * 那正是本设计要防的事。
 *
 * @param sampledAt      采样时间
 * @param cpuUsagePct    CPU 使用率（%），可为 {@code null}
 * @param load1          1 分钟负载，可为 {@code null}
 * @param load5          5 分钟负载，可为 {@code null}
 * @param load15         15 分钟负载，可为 {@code null}
 * @param memTotalKb     内存总量（KB），可为 {@code null}
 * @param memAvailableKb 可用内存（KB），可为 {@code null}
 * @param swapTotalKb    交换区总量（KB），可为 {@code null}
 * @param swapFreeKb     可用交换区（KB），可为 {@code null}
 * @param disks          磁盘<strong>用量</strong>（每个挂载点一条，来自 {@code df -kP}）
 * @param diskIo         磁盘 <strong>IO 计数</strong>（每个设备一条，来自 {@code /proc/diskstats}）
 * @param networks       网卡（每张网卡一条，含累计字节与**累计包数**）
 * @param uptimeSeconds  运行时长（秒），可为 {@code null}
 * @param tcpEstablished 已建立（{@code ESTAB}）的 TCP 连接数，可为 {@code null}
 * @param procRunning    运行中的进程数（{@code /proc/loadavg} 第 4 字段的分子），可为 {@code null}
 * @param procTotal      进程总数（同字段的分母），可为 {@code null}
 * @param osInfo         OS 信息（jsonb 字符串），可为 {@code null}
 * @param hostname       主机名，可为 {@code null}
 * @param ips            IP 地址
 * @param ports          监听端口
 */
public record HostMetrics(
        Instant sampledAt,
        BigDecimal cpuUsagePct,
        BigDecimal load1,
        BigDecimal load5,
        BigDecimal load15,
        Long memTotalKb,
        Long memAvailableKb,
        Long swapTotalKb,
        Long swapFreeKb,
        List<DiskUsage> disks,
        List<DiskIo> diskIo,
        List<NetworkUsage> networks,
        Long uptimeSeconds,
        Integer tcpEstablished,
        Integer procRunning,
        Integer procTotal,
        String osInfo,
        String hostname,
        List<String> ips,
        List<ListenPort> ports) {

    /**
     * 一个挂载点的磁盘用量。
     *
     * @param mount   挂载点
     * @param totalKb 总量（KB）
     * @param usedKb  已用（KB）
     */
    public record DiskUsage(String mount, Long totalKb, Long usedKb) {
    }

    /**
     * 一张网卡的累计计数。
     *
     * <p>⚠️ 是<strong>累计值</strong>（自开机起）而不是速率 ——
     * 速率由 M12 用两次采样的差算（{@code 01-module-design.md} D7）。
     *
     * @param iface     网卡名
     * @param rxBytes   累计接收字节
     * @param txBytes   累计发送字节
     * @param rxPackets 累计接收<strong>包数</strong>（{@code /proc/net/dev} 第 2 列）
     * @param txPackets 累计发送<strong>包数</strong>（第 10 列）
     */
    public record NetworkUsage(
            String iface, Long rxBytes, Long txBytes, Long rxPackets, Long txPackets) {
    }

    /**
     * 一个块设备的<strong>累计 IO 计数</strong>（{@code /proc/diskstats}）。
     *
     * <p>⚠️⚠️ 与 {@link DiskUsage} <strong>不是一回事</strong>：那个是「**挂载点的用量**」
     * （{@code df -kP}），这个是「**设备的 IO 计数**」。两者<strong>无法一一对应</strong> ——
     * 挂载点 → 设备需要 {@code /proc/mounts}，而它的格式随发行版变（本类刻意避开它）。
     * 因此本记录按<strong>设备</strong>组织，<strong>不复用挂载点</strong>。
     *
     * <p>⚠️ 是<strong>累计值</strong>（自开机起）—— 速率由 M12 用两次采样的差算
     * （与 {@link NetworkUsage} 同一条约定）。
     *
     * @param device     设备名（如 {@code sda}）
     * @param readBytes  累计读取字节（由 {@code /proc/diskstats} 的**扇区数 × 512** 得到）
     * @param writeBytes 累计写入字节
     */
    public record DiskIo(String device, Long readBytes, Long writeBytes) {
    }

    /**
     * 一个监听端口。
     *
     * @param port        端口号
     * @param protocol    协议（{@code tcp} / {@code udp}）
     * @param bindAddress 绑定地址，可为 {@code null}
     * @param processName 占用该端口的进程名，可为 {@code null}
     *
     * <p>⚠️ **它来自 {@code ss -p} 的 {@code users:(("sshd",pid=...,fd=...))} 段**
     * （格式一手核对自 {@code iproute2/misc/ss.c}：{@code ("%s",pid=%d,%sfd=%d)}）。
     * <p>⚠️ **解析不到时留 {@code null}**：非 root 采集时部分 socket 没有 {@code users:} 段，
     * 那是**正常情况**，不是错误（契约 §2.9 承诺了这个字段，但承诺的是「有则给」）。
     */
    public record ListenPort(int port, String protocol, String bindAddress, String processName) {
    }
}
