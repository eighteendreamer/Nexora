package com.nexora.monitor.domain.model;

/**
 * 探测类型（{@code 02-domain-model.md} §3.1）。
 *
 * <h2>⚠️⚠️ 与「指标」里的同名概念<u>不是一回事</u></h2>
 * <table border="1">
 *   <caption>同名不同物</caption>
 *   <tr><th>本枚举</th><th>⚠️ 不是</th></tr>
 *   <tr><td>{@link #TCP} —— <strong>建连探测</strong>（一个<strong>动作</strong>，本模块发起）</td>
 *       <td>{@link MetricKind#TCP_CONNECTIONS} —— <strong>连接数</strong>（一个<strong>读数</strong>，来自 M10）</td></tr>
 *   <tr><td>{@link #PORT} —— 「<strong>我能不能连上</strong>」</td>
 *       <td>M10 的 {@code infra.server_port} —— 「<strong>它开着</strong>」（一份清单）</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>判据：「我连得上」与「它开着」是两个事实</strong> ——
 * 前者还包含防火墙、路由、DNS、TLS。把两者混为一谈，会在
 * 「端口开着但连不上」时<strong>报不出任何问题</strong>。
 *
 * <p>⚠️ <strong>命名纪律</strong>：代码里<strong>不许</strong>出现裸的
 * {@code tcp} / {@code port} —— 必须写成 {@code probeTcp} / {@code probePort}，
 * <strong>让「读数」与「动作」在名字上就分得开</strong>。
 */
public enum ProbeKind {

    /** HTTP 探测（发一个 GET，看状态码与响应时间）。 */
    HTTP,

    /** TCP 建连探测。 */
    TCP,

    /** 端口连通性探测（语义上是 TCP 的一个特例，但配置形态不同：只填端口）。 */
    PORT;

    /**
     * 是否<strong>必须</strong>归属一台服务器。
     *
     * <p>⚠️ 理由不是「技术上做不到」，而是<strong>语义</strong>：
     * {@code TCP}/{@code PORT} 探测的对象是<strong>一台服务器</strong>，
     * 而 HTTP 探测的对象是一个<strong>服务</strong>（可能在 LB 后面）。
     *
     * @return 必须归属服务器返回 {@code true}
     */
    public boolean requiresServer() {
        return this != HTTP;
    }
}
