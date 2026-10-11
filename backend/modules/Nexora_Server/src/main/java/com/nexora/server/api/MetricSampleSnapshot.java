package com.nexora.server.api;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 一条<strong>主机指标样本</strong>的对外快照（M12 Monitor 读它做聚合）。
 *
 * <h2>⚠️⚠️ 所有数值字段都可为 {@code null} —— 「采不到」不是 0</h2>
 * <p>这是 {@code 03-database-design.md} §3.6 的同一条判据，落到<strong>对外契约</strong>上：
 * 若把 {@code null} 转成 0，那么「CPU 0%」与「没采到」在消费方那里
 * <strong>不可区分</strong> —— 而 M12 画出来的曲线会把「没采到」画成「<strong>CPU 空闲</strong>」。
 *
 * <p>⚠️ <strong>因此本记录刻意<u>不做</u>任何「默认值」</strong> ——
 * 消费方必须自己处理 {@code null}。
 *
 * <h2>⚠️ 三个 jsonb 字段是<strong>原始字符串</strong></h2>
 * <p>{@code diskJson} / {@code diskIoJson} / {@code netJson} 是 JSON 数组的<strong>原文</strong>
 * （形状见 {@code 03-database-design.md} §3.6）。⚠️ <strong>刻意不在这里解析成结构化类型</strong> ——
 * 那会把「JSON 的形状」变成跨模块契约的一部分，而它已经在库层有守卫
 * （{@code ck_metric_*_is_array}）。
 *
 * <h2>⚠️ 这是<strong>只读快照</strong>，不含任何凭据</h2>
 * <p>与 {@link ServerSnapshot} 同一条纪律：跨模块给「能做某件事的能力」，
 * 不给「做那件事的原料」。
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
 * @param diskJson       磁盘<strong>用量</strong>的 jsonb 原文，可为 {@code null}
 * @param diskIoJson     磁盘 <strong>IO 计数</strong>的 jsonb 原文，可为 {@code null}
 * @param netJson        网卡的 jsonb 原文，可为 {@code null}
 * @param uptimeSeconds  运行时长（秒），可为 {@code null}
 * @param tcpEstablished 已建立的 TCP 连接数，可为 {@code null}
 * @param procRunning    运行中的进程数，可为 {@code null}
 * @param procTotal      进程总数，可为 {@code null}
 */
public record MetricSampleSnapshot(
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
}
