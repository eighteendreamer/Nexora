package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.ContainerMetric;
import java.util.List;

/**
 * 容器指标响应（{@code 04-api-contract} §2.6）。
 *
 * <h2>⚠️ 可空字段的语义：{@code null} = <u>不可得</u>，不是 0</h2>
 * <p>速率类字段为 {@code null} 的情形（第二个抓取点缺样本 / 计数器重置 /
 * 第二次抓取失败）见 {@link ContainerMetric} —— ⚠️ <strong>前端必须把它们渲染成
 * 「—」或「不可得」，不许补 0</strong>（补 0 = 把「采不到」说成「容器空闲」）。
 *
 * <h2>⚠️ 「采不到 cAdvisor」不在本 DTO 里</h2>
 * <p>它走平台信封的 <strong>{@code degradations}</strong>
 * （{@code Result.success(data, degradations)}）——
 * 本 DTO 的 {@code containers} 为空列表时，调用方<strong>必须看 {@code degradations}</strong>
 * 才能区分「没有容器」与「cAdvisor 不可达」。
 *
 * @param containers 容器列表（按名字升序；不可达时为空）
 */
public record ContainerMetricsResponse(List<ContainerView> containers) {

    /**
     * 由领域指标转换。
     *
     * @param metrics 领域指标
     * @return 响应
     */
    public static ContainerMetricsResponse from(List<ContainerMetric> metrics) {
        return new ContainerMetricsResponse(metrics.stream().map(ContainerView::from).toList());
    }

    /**
     * 单个容器的视图。
     *
     * @param containerId             容器 id（64 位十六进制，可空 —— cgroup 名里提取不到时为 {@code null}）
     * @param name                    容器名（显示键）
     * @param image                   镜像名
     * @param cpuPercent              CPU 使用率（<strong>单核百分比</strong>，可空；多核可超 100）
     * @param memoryUsedBytes         内存使用（可空）
     * @param memoryLimitBytes        内存上限（可空 = 未设上限）
     * @param networkRxBytesPerSecond 网络接收速率（可空）
     * @param networkTxBytesPerSecond 网络发送速率（可空）
     * @param diskReadBytesPerSecond  磁盘读速率（可空）
     * @param diskWriteBytesPerSecond 磁盘写速率（可空）
     * @param restartCount            重启次数（缺标签 = 0 是真实值）
     */
    public record ContainerView(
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

        /**
         * 由领域指标转换。
         *
         * @param metric 领域指标
         * @return 视图
         */
        public static ContainerView from(ContainerMetric metric) {
            return new ContainerView(
                    metric.containerId(),
                    metric.name(),
                    metric.image(),
                    metric.cpuPercent(),
                    metric.memoryUsedBytes(),
                    metric.memoryLimitBytes(),
                    metric.networkRxBytesPerSecond(),
                    metric.networkTxBytesPerSecond(),
                    metric.diskReadBytesPerSecond(),
                    metric.diskWriteBytesPerSecond(),
                    metric.restartCount());
        }
    }
}
