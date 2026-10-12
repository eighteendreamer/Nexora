package com.nexora.monitor.domain.port;

import com.nexora.monitor.domain.model.ContainerMetric;
import java.util.List;

/**
 * 容器指标数据源端口（{@code 00-scope} D5 / {@code 01-module-design} D111）。
 *
 * <h2>⚠️ 它为什么存在：容器指标<u>不经 M10</u></h2>
 * <p>M10 采的是<strong>主机级</strong>指标（{@code server_metric_sample}），
 * M11 只<strong>发现</strong>容器（清单），<strong>都不采集</strong> per-container 指标。
 * → 用户拍板的来源（{@code 00-scope} §9.4）是 <strong>cAdvisor</strong>，
 * 由本端口把它关在接口后面 —— 换数据源（如将来的 Agent、Docker API）<strong>不动</strong>应用层。
 *
 * <h2>⚠️ 端口回答「调用方的问题」，不泄漏 cAdvisor 的表结构</h2>
 * <p>调用方问的是「<strong>这台服务器的容器现在怎么样</strong>」——
 * 因此出口是 {@link ContainerMetric}（CPU% / 内存 / 速率 / 重启次数），
 * ⚠️ <strong>不是</strong> cAdvisor 的 Prometheus 指标族与标签
 * （{@code MEMORY.md} 4.17：端口的输入输出都是<strong>领域形状</strong>）。
 * 「两次抓取算差分」「计数器重置丢弃」这类实现细节全部在适配器里。
 *
 * <h2>⚠️⚠️ 失败用<u>返回值</u>表达，不让异常穿出</h2>
 * <p>与 {@link ProbeTransport} 同一条判据：<strong>「连不上 cAdvisor」不是异常</strong>——
 * 它是对「这台机器的容器可观测性」的一个<strong>正常回答</strong>
 * （没人部署 cAdvisor 是完全正常的状态）。⚠️ 若用异常表达，
 * 应用层要为「值 + 异常」写两条路径，而它们最终都要变成
 * 「空列表 + 一条降级说明」—— 两条路径会漂移。
 *
 * <h2>⚠️ 地址安全模型：与 M10 的心跳<u>同一信任级</u>，不加出站策略闸</h2>
 * <p>{@link Endpoint} 的 {@code host} 来自 <strong>M10 的服务器记录</strong>
 * （租户登记、用于 SSH 管理的那一台）—— M10 的心跳已经直接连它的 {@code host}，
 * <strong>不</strong>过 {@code OutboundAddressPolicy}（该策略是为<strong>探测</strong>设计的：
 * 探测目标是用户<strong>当场输入的任意 URL</strong>，而服务器是<strong>已登记的资产</strong>；
 * ⚠️ 且服务器通常是私网地址 —— 套用「只许公网」的策略会让本功能在真实部署里<strong>全灭</strong>）。
 * <p>适配器仍做了四条<strong>廉价的收敛</strong>（{@code 01} D111 逐条）：固定路径 {@code /metrics}、
 * <strong>不跟随重定向</strong>（跟随会跑到「不在这条记录里」的另一个地址）、
 * 响应体上限、连接/请求超时；<strong>不带任何凭据</strong>。
 *
 * @see Endpoint
 * @see Snapshot
 */
public interface ContainerMetricPort {

    /**
     * 抓取一台服务器上容器的实时指标。
     *
     * <p>⚠️ 实现<strong>可能</strong>耗时到秒级（cAdvisor 的 CPU / 网络 / IO 是
     * 累计计数器，算速率需要<strong>两个抓取点</strong>）——
     * 调用方应把它当作一次「采集」而不是一次普通读。
     *
     * @param endpoint cAdvisor 端点（来自 M10 的服务器记录 + 租户配置的端口）
     * @return 快照（<strong>可达与不可达都走这里</strong>）
     */
    Snapshot fetch(Endpoint endpoint);

    /**
     * cAdvisor 端点（{@code host} 来自 M10 的服务器记录）。
     *
     * @param host 主机名或 IP
     * @param port cAdvisor 监听端口（租户配置，缺省 8080）
     */
    record Endpoint(String host, int port) {
    }

    /**
     * 一次抓取的结果。
     *
     * <p>⚠️ {@code available == false} 时 {@code containers} <strong>必须是空列表</strong>
     * 且 {@code failureReason} 非空；{@code available == true} 时相反
     * （列表可空 —— 「一台容器都没有」是合法状态，它<strong>不是</strong>不可达）。
     *
     * @param containers    容器指标（不可达时为空列表）
     * @param available     cAdvisor 是否可达且响应可解析
     * @param failureReason 不可达的<strong>稳定原因码</strong>（如 {@code CONNECT_REFUSED}），
     *                      可达时为空；⚠️ 不面向最终用户（界面文案由应用层的降级提示给）
     */
    record Snapshot(List<ContainerMetric> containers, boolean available, String failureReason) {

        /**
         * 构造「可达」快照。
         *
         * @param containers 容器指标
         * @return 快照
         */
        public static Snapshot available(List<ContainerMetric> containers) {
            return new Snapshot(List.copyOf(containers), true, null);
        }

        /**
         * 构造「不可达」快照。
         *
         * @param failureReason 稳定原因码
         * @return 快照
         */
        public static Snapshot unavailable(String failureReason) {
            return new Snapshot(List.of(), false, failureReason);
        }
    }
}
