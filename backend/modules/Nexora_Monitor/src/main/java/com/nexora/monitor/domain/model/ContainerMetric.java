package com.nexora.monitor.domain.model;

/**
 * 一个容器的<strong>实时指标快照</strong>（{@code 04-api-contract} §2.6 / {@code §22} 的容器监控 5 项）。
 *
 * <h2>⚠️ 它是<u>实时读数</u>，不是历史序列</h2>
 * <p>与 {@code MetricBucket}（服务端指标<strong>有历史</strong>、存库、可画曲线）刻意不同：
 * 容器指标<strong>不落库</strong>（{@code §59} 的四档保留期<strong>不含</strong>容器数据）——
 * 本类型是一次抓取的<strong>即时视图</strong>，页面刷新即更新。
 * ⚠️ 因此它<strong>没有</strong>时间戳字段：调用方拿到它就是「刚刚」。
 *
 * <h2>⚠️ 可空字段的语义：{@code null} = <u>不可得</u>，不是 0</h2>
 * <p>速率类字段（{@code cpuPercent} / 三个 {@code *BytesPerSecond}）来自
 * <strong>两个抓取点的差分</strong>。以下情形会得到 {@code null}：
 * <ul>
 *   <li>第二个抓取点缺该容器的该族指标（容器刚启动 / 指标未启用）；</li>
 *   <li><strong>计数器重置</strong>（容器重启 → 差分为负）—— ⚠️ 与
 *       {@code MetricAggregator} 同一条规则：<strong>丢弃该点，不取绝对值</strong>
 *       （取绝对值会造出一个巨大的假尖峰）；</li>
 *   <li>第二次抓取失败（那一次<strong>所有</strong>速率都是 {@code null}，
 *       但内存等<strong>仪表</strong>仍来自第一次抓取 —— 读降级，{@code MEMORY.md} 4.3）。</li>
 * </ul>
 * ⚠️ <strong>把 {@code null} 渲染成 0 会让「采集不可得」变成「容器空闲」</strong>——
 * 与「{@code null} 不画成 0」同一条判据（{@code 02} §6.1）。
 *
 * @param containerId         容器 id（从 cgroup 名里提取的 64 位十六进制，可空 —— 提取不到时为 {@code null}）
 * @param name                Docker 容器名（cAdvisor 的 {@code name} 标签）—— <strong>本快照的显示键</strong>
 * @param image               镜像名（cAdvisor 的 {@code image} 标签）
 * @param cpuPercent          CPU 使用率（<strong>单核百分比</strong>，可空）——
 *                            ⚠️ 与 {@code docker stats} 同口径：多核可超 100%
 * @param memoryUsedBytes     内存使用量（可空）
 * @param memoryLimitBytes    内存上限（可空 = <strong>未设上限</strong>或不得而知）
 * @param networkRxBytesPerSecond 网络接收速率（可空）
 * @param networkTxBytesPerSecond 网络发送速率（可空）
 * @param diskReadBytesPerSecond  磁盘读取速率（可空）
 * @param diskWriteBytesPerSecond 磁盘写入速率（可空）
 * @param restartCount        重启次数（⚠️ {@code 0} 是<strong>真实值</strong>：
 *                            cAdvisor 仅在 &gt; 0 时输出 {@code restartcount} 标签，<strong>缺标签 = 0 次</strong>）
 */
public record ContainerMetric(
        String containerId,
        String name,
        String image,
        Double cpuPercent,
        Long memoryUsedBytes,
        Long memoryLimitBytes,
        Double networkRxBytesPerSecond,
        Double networkTxBytesPerSecond,
        Double diskReadBytesPerSecond,
        Double diskWriteBytesPerSecond,
        int restartCount) {
}
