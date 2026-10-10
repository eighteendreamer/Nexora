package com.nexora.notification.adapter.output.sender;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * 域名解析（{@code 01-module-design} D105 第 2 道闸的输入）。
 *
 * <h2>⚠️⚠️ 它为什么是一个接口</h2>
 * <p>SSRF 的第 2 道闸要<strong>「解析后校验 IP」</strong>，而「解析」是 I/O、结果取决于外网。
 * 把它抽成接口后，测试可以<strong>注入一个桩 resolver</strong>，直接给出
 * {@code 10.1.2.3} / {@code 127.0.0.1} / {@code 169.254.169.254} 这些地址 ——
 * <strong>不必真的去连一个内网地址</strong>（{@code MEMORY.md} 2.7 第 ③ 条）。
 *
 * <p>⚠️ 另一个同样重要的理由：用例 54 要求「域名只解析<strong>一次</strong>，
 * 且连接用的是<strong>已校验的那个 IP</strong>（否则「校验 A、连 B」）」——
 * 那需要一个能<strong>计数</strong>的 resolver 才测得出，而真实
 * {@code InetAddress} 没有这个可观察点。
 */
interface HostResolver {

    /**
     * 解析域名。
     *
     * @param host 主机名（不含端口）
     * @return 全部解析结果（<strong>可能多条</strong> —— 每一条都要校验）
     * @throws UnknownHostException 解析失败
     */
    List<InetAddress> resolve(String host) throws UnknownHostException;
}
