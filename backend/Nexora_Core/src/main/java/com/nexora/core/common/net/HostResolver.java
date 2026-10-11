package com.nexora.core.common.net;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * 域名解析接缝（{@link OutboundAddressPolicy} 的输入）。
 *
 * <h2>⚠️⚠️ 它为什么是一个<u>接口</u>（而不是直接调 {@code InetAddress}）</h2>
 * <p>SSRF 的第 2 道闸要<strong>「解析后校验 IP」</strong>，而「解析」是 I/O、结果取决于外网。
 * 把它抽成接口后，测试可以<strong>注入一个桩 resolver</strong>，直接给出
 * {@code 10.1.2.3} / {@code 127.0.0.1} / {@code 169.254.169.254} 这些地址 ——
 * <strong>不必真的去连一个内网地址</strong>（{@code MEMORY.md} 2.7 第 ③ 条）。
 *
 * <p>⚠️⚠️ <strong>另一个同样重要的理由（一条安全要求）</strong>：
 * 域名必须<strong>只解析一次</strong>，且<strong>连接时用的是<u>已校验</u>的那个 IP</strong> ——
 * 否则是「校验 A、连 B」（TOCTOU / DNS rebinding）。
 * 而这条要求<strong>需要一个能计数的 resolver 才测得出</strong>，
 * 真实 {@code InetAddress} 没有这个可观察点。
 *
 * <h2>⚠️ 上提到 Core 的原因</h2>
 * <p>与 {@link OutboundAddressPolicy} 同一条理由（{@code ROADMAP.md} §5.5 的 TD-12）：
 * M20 的 Webhook 出站与 M12 的探测<strong>都要</strong>这个接缝，
 * 而上面那条「只解析一次」的<strong>安全要求</strong>若各写一份，
 * 第二份很可能<strong>丢掉它</strong>（丢掉的后果是静默的）。
 */
public interface HostResolver {

    /**
     * 解析域名。
     *
     * @param host 主机名（不含端口）
     * @return 全部解析结果（<strong>可能多条</strong> —— 每一条都要校验）
     * @throws UnknownHostException 解析失败
     */
    List<InetAddress> resolve(String host) throws UnknownHostException;
}
