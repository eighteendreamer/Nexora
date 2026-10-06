package com.nexora.resource.domain.model;

import java.util.List;

/**
 * 一个被发现出来的 Nginx 站点。
 *
 * <h2>⚠️⚠️ {@code siteKey} 是哈希 —— 为什么</h2>
 * <p>自然键是「{@code server_name} 组合 + {@code listen} 组合」，
 * 而它是<strong>变长列表的组合</strong>：
 * <ol>
 *   <li><strong>不能直接做唯一约束</strong> —— {@code jsonb} 数组<strong>顺序不同就不相等</strong>，
 *       而 {@code nginx -T} 里 {@code server_name} 的顺序<strong>无意义</strong>；</li>
 *   <li><strong>拼成文本会超 btree 上限</strong>（约 2704 字节）——
 *       一个 {@code server} 块可以有几十个 {@code server_name}。</li>
 * </ol>
 * <p>→ 存一个<strong>确定性计算的</strong> {@code siteKey = sha256(排序后的两个列表)}。
 * <p>⚠️ <strong>代价</strong>：键不可读；缓解是 {@code serverNames} / {@code listenPorts}
 * 都存着，查询与展示都走它们。
 *
 * @param siteKey      自然键（sha256 十六进制）
 * @param serverNames  {@code server_name} 列表（**顺序无关**，可为 {@code ['_']}）
 * @param listenPorts  {@code listen} 列表（**顺序无关**）
 * @param configFile   配置文件路径（可为 {@code null}）
 * @param rootPath     {@code root} 指令（可为 {@code null}）
 * @param proxyPasses  {@code proxy_pass} 列表（可为空列表）
 */
public record DiscoveredNginxSite(
        String siteKey,
        List<NginxServerName> serverNames,
        List<String> listenPorts,
        String configFile,
        String rootPath,
        List<String> proxyPasses) {

    /**
     * 构造并归一化。
     *
     * @param serverNames 域名列表
     * @param listenPorts 监听端口列表
     * @param proxyPasses 上游列表
     */
    public DiscoveredNginxSite {
        serverNames = serverNames == null ? List.of() : List.copyOf(serverNames);
        listenPorts = listenPorts == null ? List.of() : List.copyOf(listenPorts);
        proxyPasses = proxyPasses == null ? List.of() : List.copyOf(proxyPasses);
    }
}
