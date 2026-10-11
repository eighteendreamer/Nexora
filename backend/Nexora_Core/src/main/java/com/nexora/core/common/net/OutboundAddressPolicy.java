package com.nexora.core.common.net;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * 出站地址策略 —— <strong>「这个已解析的 IP 能不能连」的唯一实现</strong>。
 *
 * <h2>⚠️⚠️ 它为什么在 Core（而不是各模块各写一份）</h2>
 * <p>这条规则最初只服务 M20 的 Webhook 出站，因此当时**刻意写成 package-private**
 * （{@code MEMORY.md} 1.8：只在<strong>一个模块内</strong>用的形状应当 package-private，
 * 暴露会让调用方以为它是值对象）—— <strong>在那个时点是对的</strong>。
 *
 * <p>⚠️ 而 <strong>M12 的「探测」也要打<u>用户给的</u> URL / 主机</strong>
 * （实施文档 §22 的应用监控：HTTP / TCP / Port / Response Time）→
 * 同一条规则会有<strong>两份实现</strong>（违反 {@code AGENTS.md} 硬约束 2）。
 * 因此按 <strong>{@code ROADMAP.md} §5.5 的 TD-12</strong> 上提到 Core。
 *
 * <p>⚠️ <strong>趁第 2 份还没写出来时上提，成本最低</strong> ——
 * 与 TD-1（物化路径，已有 4 份）不同，本条是「第 2 份即将诞生」。
 *
 * <h2>⚠️⚠️ 它为什么是<u>纯函数</u></h2>
 * <p>它<strong>不查 DNS</strong>（那是 {@link HostResolver} 的事）—— 只回答
 * 「<strong>这个已经解析出来的 IP 能不能连</strong>」。因此它可以<strong>完全脱离网络</strong>测试
 * （{@code MEMORY.md} 2.7 第 ③ 条：能做成纯函数的检查就不要用网络测 ——
 * 网络测慢、不稳，且<strong>测不出「检查发生在哪一层」</strong>）。
 *
 * <h2>⚠️⚠️ 为什么必须校验「解析后的 IP」而不是主机名</h2>
 * <p>{@code evil.example.com} 可以解析到 {@code 127.0.0.1}（<strong>DNS rebinding</strong> 是同一族）。
 * 只查域名等于没查。
 *
 * <h2>⚠️ 被拒的段</h2>
 * <table border="1">
 *   <caption>被拒的地址段</caption>
 *   <tr><th>段</th><th>为什么危险</th></tr>
 *   <tr><td>{@code 127.0.0.0/8}、{@code ::1}</td><td>回环 —— 打本机上的其它服务</td></tr>
 *   <tr><td>{@code 10/8}、{@code 172.16/12}、{@code 192.168/16}、{@code fc00::/7}</td>
 *       <td>内网 —— 横向移动</td></tr>
 *   <tr><td>{@code 169.254.0.0/16}、{@code fe80::/10}</td>
 *       <td>链路本地 —— <strong>{@code 169.254.169.254} 是云元数据端点，SSRF 最经典的攻击目标</strong></td></tr>
 *   <tr><td>{@code 0.0.0.0}、{@code ::}</td><td>未指定地址</td></tr>
 *   <tr><td>{@code 100.64.0.0/10}</td><td>运营商级 NAT（CGNAT）—— 常被用来穿透到内网</td></tr>
 *   <tr><td>{@code 192.0.0.0/24}、{@code 198.18.0.0/15}</td><td>保留 / 基准测试段</td></tr>
 *   <tr><td>{@code 224.0.0.0/4}、{@code 240.0.0.0/4}</td><td>组播 / 保留（含广播 {@code 255.255.255.255}）</td></tr>
 *   <tr><td>{@code ::ffff:a.b.c.d}（IPv4-mapped）</td>
 *       <td>⚠️ <strong>是一条绕过路径</strong> —— 只看「是不是 IPv6」会放过它，必须取出内嵌的 IPv4 再判</td></tr>
 * </table>
 *
 * <p>⚠️ <strong>判据：白名单式的「未知族一律拒绝」比黑名单式更安全</strong> ——
 * 将来出现新地址族时，默认是拒绝而不是放行。
 *
 * <h2>⚠️ 用法</h2>
 * <p>调用方<strong>必须</strong>先经 {@link HostResolver} 解析，再<strong>逐条</strong>校验
 * <strong>全部</strong>解析结果（只查第一条会让「第一条公网、第二条内网」漏过去），
 * 且<strong>连接时用已校验的那个 IP</strong>（否则是「校验 A、连 B」）。
 */
public final class OutboundAddressPolicy {

    private OutboundAddressPolicy() {
    }

    /**
     * 判定一个已解析的地址是否<strong>必须被拒绝</strong>。
     *
     * @param address 已解析的地址
     * @return {@code true} 表示落在禁止段（应拒绝投递 / 探测）
     */
    public static boolean isBlocked(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            return isBlockedIpv4(bytes);
        }
        if (address instanceof Inet6Address) {
            return isBlockedIpv6(bytes);
        }
        // ⚠️ 未知地址族 → **保守拒绝**（白名单式判定）
        return true;
    }

    /**
     * IPv4 的补充段（前五个 {@code isXxx} 判定覆盖不到的那些）。
     *
     * @param b 4 字节地址
     * @return {@code true} 表示落在禁止段
     */
    private static boolean isBlockedIpv4(byte[] b) {
        int first = b[0] & 0xFF;
        int second = b[1] & 0xFF;
        // 100.64.0.0/10 —— CGNAT
        if (first == 100 && second >= 64 && second <= 127) {
            return true;
        }
        // 192.0.0.0/24 —— IETF 协议分配
        if (first == 192 && second == 0 && (b[2] & 0xFF) == 0) {
            return true;
        }
        // 198.18.0.0/15 —— 基准测试
        if (first == 198 && (second == 18 || second == 19)) {
            return true;
        }
        // 240.0.0.0/4 —— 保留（含 255.255.255.255 广播）
        return first >= 240;
    }

    /**
     * IPv6 的补充段（{@code fc00::/7} 与 IPv4-mapped）。
     *
     * @param b 16 字节地址
     * @return {@code true} 表示落在禁止段
     */
    private static boolean isBlockedIpv6(byte[] b) {
        // fc00::/7 —— 唯一本地地址（ULA）。⚠️ isSiteLocalAddress 只覆盖 fec0::/10，不含它
        if ((b[0] & 0xFE) == 0xFC) {
            return true;
        }
        // ::ffff:a.b.c.d —— IPv4-mapped，**必须取出内嵌的 IPv4 再判**
        boolean mappedPrefix = true;
        for (int i = 0; i < 10; i++) {
            if (b[i] != 0) {
                mappedPrefix = false;
                break;
            }
        }
        if (mappedPrefix && (b[10] & 0xFF) == 0xFF && (b[11] & 0xFF) == 0xFF) {
            return isBlockedIpv4(new byte[] {b[12], b[13], b[14], b[15]});
        }
        return false;
    }
}
