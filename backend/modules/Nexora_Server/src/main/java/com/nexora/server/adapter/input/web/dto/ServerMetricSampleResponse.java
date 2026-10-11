package com.nexora.server.adapter.input.web.dto;

import com.nexora.server.domain.repository.ServerMetricSampleRepository;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * 指标样本响应（{@code 04-api-contract.md} §2.3）。
 *
 * <h2>⚠️⚠️ <u>所有</u>数值字段可为 {@code null} —— 前端必须渲染成「—」</h2>
 * <p>「采集不到」与「CPU 0%」是两件事（{@code 03-database-design.md} §3.6）。
 * <p><strong>把 {@code null} 渲染成 {@code 0%} 会把「没采到」画成「CPU 空闲」</strong>
 * —— 而那是一个会误导运维判断的错误。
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
 * @param diskJson       磁盘<strong>用量</strong>（jsonb 字符串），可为 {@code null}
 * @param diskIoJson     磁盘 <strong>IO 计数</strong>（jsonb 字符串），可为 {@code null}
 * @param netJson        网卡（jsonb 字符串），可为 {@code null}
 * @param uptimeSeconds  运行时长（秒），可为 {@code null}
 * @param tcpEstablished 已建立的 TCP 连接数，可为 {@code null}
 * @param procRunning    运行中的进程数，可为 {@code null}
 * @param procTotal      进程总数，可为 {@code null}
 */
public record ServerMetricSampleResponse(
        Instant sampledAt,
        BigDecimal cpuUsagePct,
        BigDecimal load1,
        BigDecimal load5,
        BigDecimal load15,
        Long memTotalKb,
        Long memAvailableKb,
        Long swapTotalKb,
        Long swapFreeKb,
        String diskJson,
        String diskIoJson,
        String netJson,
        Long uptimeSeconds,
        Integer tcpEstablished,
        Integer procRunning,
        Integer procTotal) {

    /**
     * 从读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static ServerMetricSampleResponse from(
            ServerMetricSampleRepository.MetricSampleView view) {
        return new ServerMetricSampleResponse(
                view.sampledAt(), view.cpuUsagePct(), view.load1(), view.load5(), view.load15(),
                view.memTotalKb(), view.memAvailableKb(), view.swapTotalKb(), view.swapFreeKb(),
                view.diskJson(), view.diskIoJson(), view.netJson(), view.uptimeSeconds(),
                view.tcpEstablished(), view.procRunning(), view.procTotal());
    }
}
