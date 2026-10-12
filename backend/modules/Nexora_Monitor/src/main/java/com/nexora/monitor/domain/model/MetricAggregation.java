package com.nexora.monitor.domain.model;

/**
 * 指标的聚合方式（{@code 02-domain-model.md} §7.2）。
 *
 * <h2>⚠️⚠️ 它决定「能不能直接求平均」</h2>
 * <ul>
 *   <li>{@link #GAUGE} —— <strong>仪表</strong>：直接 {@code avg} / {@code min} / {@code max}；</li>
 *   <li>{@link #COUNTER} —— <strong>累计计数器</strong>：⚠️ <strong>必须先差分求速率，再对速率聚合</strong>。</li>
 * </ul>
 *
 * <p>⚠️⚠️ <strong>对累计值直接求平均是错的</strong> —— 那会得到一个
 * 「平均累计字节数」，它<strong>随机器运行时长单调增长</strong>，
 * 而曲线看起来<strong>完全正常</strong>（只是斜着涨）。
 *
 * <p>⚠️ 本枚举会<strong>随查询响应回显</strong>（{@code 04} §3.1）——
 * 前端据此决定 y 轴单位与「不要再做累计类处理」。
 */
public enum MetricAggregation {

    /** 仪表：值本身有意义（CPU 使用率 / 内存 / 负载 / 连接数 / 进程数 / 磁盘用量）。 */
    GAUGE,

    /** 累计计数器：只有两次采样的<strong>差</strong>有意义（网络字节·包数 / 磁盘 IO 字节）。 */
    COUNTER
}
