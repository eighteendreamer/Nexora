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
 * @param disks          磁盘（每个挂载点一条）
 * @param networks       网卡（每张网卡一条）
 * @param uptimeSeconds  运行时长（秒），可为 {@code null}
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
        List<NetworkUsage> networks,
        Long uptimeSeconds,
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
     * @param iface   网卡名
     * @param rxBytes 累计接收字节
     * @param txBytes 累计发送字节
     */
    public record NetworkUsage(String iface, Long rxBytes, Long txBytes) {
    }

    /**
     * 一个监听端口。
     *
     * @param port        端口号
     * @param protocol    协议（{@code tcp} / {@code udp}）
     * @param bindAddress 绑定地址，可为 {@code null}
     */
    public record ListenPort(int port, String protocol, String bindAddress) {
    }
}
