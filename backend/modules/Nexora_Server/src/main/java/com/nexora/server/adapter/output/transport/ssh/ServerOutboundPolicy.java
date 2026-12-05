package com.nexora.server.adapter.output.transport.ssh;

import com.nexora.core.common.net.HostResolver;
import com.nexora.core.common.net.OutboundAddressPolicy;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.infrastructure.ServerOutboundProperties;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 服务器 SSH 出站地址守卫（SEC-01：复用 Core {@link OutboundAddressPolicy} + {@link HostResolver}）。
 *
 * <p>四步防线（与 M12 探测、M20 Webhook 同源）：
 * <ol>
 *   <li>剥离 IPv6 字面量的方括号；</li>
 *   <li>经 {@link HostResolver} <strong>只解析一次</strong>；</li>
 *   <li>当 {@code blockPrivateAddresses = true} 时，逐条校验<strong>全部</strong>解析结果：
 *       若命中 {@link OutboundAddressPolicy#isBlocked} 且未命中运维显式配置的
 *       {@code allowed-cidrs} 白名单，立即拒绝（不发出任何 TCP 包）；</li>
 *   <li>返回已校验的 IP 字面量供 {@link SshTransport} 直连，阻断 DNS 重绑定（TOCTOU）。</li>
 * </ol>
 */
@Component("serverOutboundPolicy")
public class ServerOutboundPolicy {

    private static final Logger LOG = LoggerFactory.getLogger(ServerOutboundPolicy.class);

    private final HostResolver hostResolver;
    private final boolean blockPrivateAddresses;
    private final List<CidrRule> allowedRules;

    public ServerOutboundPolicy(
            HostResolver hostResolver, ServerOutboundProperties properties) {
        this.hostResolver = hostResolver;
        this.blockPrivateAddresses = properties.isBlockPrivateAddresses();
        this.allowedRules = parseAllowlist(properties.getAllowedCidrs());
    }

    /**
     * 解析并校验目标主机，返回可供 SSH 客户端直连的已校验 IP 地址。
     *
     * @param host 服务器地址值对象
     * @return 已校验的 IP 地址字符串
     * @throws IOException 无法解析或命中出站拦截策略
     */
    public String resolveAndValidate(HostAddress host) throws IOException {
        String raw = unwrapBrackets(host.value());
        List<InetAddress> addresses = hostResolver.resolve(raw);
        if (addresses == null || addresses.isEmpty()) {
            throw new UnknownHostException("无法解析目标地址");
        }
        if (blockPrivateAddresses) {
            for (InetAddress address : addresses) {
                if (OutboundAddressPolicy.isBlocked(address) && !isAllowed(address)) {
                    // 刻意不将具体 IP 放进异常文案，避免构成内网探测 oracle
                    LOG.debug("SSH 出站被安全策略拦截（目标落在私网/回环/元数据段且不在白名单内）");
                    throw new OutboundBlockedException(
                            "目标地址命中出站安全拦截策略，禁止建立连接");
                }
            }
        }
        return addresses.get(0).getHostAddress();
    }

    private boolean isAllowed(InetAddress address) {
        for (CidrRule rule : allowedRules) {
            if (rule.matches(address)) {
                return true;
            }
        }
        return false;
    }

    private static String unwrapBrackets(String value) {
        if (value.length() >= 2 && value.charAt(0) == '[' && value.charAt(value.length() - 1) == ']') {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static List<CidrRule> parseAllowlist(List<String> rawEntries) {
        if (rawEntries == null || rawEntries.isEmpty()) {
            return List.of();
        }
        List<CidrRule> rules = new ArrayList<>(rawEntries.size());
        for (String entry : rawEntries) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            rules.add(CidrRule.parse(entry.trim()));
        }
        return List.copyOf(rules);
    }

    /**
     * 出站拦截异常（继承 {@link IOException}；文案刻意不含 {@code host}/{@code key}/{@code auth}
     * 等提示词，确保 {@code SshTransport.classify} 统一归为 {@code OTHER} / {@code SERVER_UNREACHABLE}）。
     */
    static final class OutboundBlockedException extends IOException {

        OutboundBlockedException(String message) {
            super(message);
        }
    }

    /** CIDR 规则（支持 IPv4 与 IPv6 掩码前缀匹配）。 */
    private record CidrRule(byte[] networkBytes, int prefixLength) {

        static CidrRule parse(String raw) {
            int slash = raw.indexOf('/');
            String ipPart = slash < 0 ? raw : raw.substring(0, slash).trim();
            ipPart = unwrapBrackets(ipPart);
            InetAddress base;
            try {
                base = InetAddress.getByName(ipPart);
            } catch (UnknownHostException ex) {
                throw new IllegalArgumentException("非法的出站白名单地址：" + raw, ex);
            }
            byte[] bytes = base.getAddress();
            int maxBits = bytes.length * 8;
            int prefix = maxBits;
            if (slash >= 0) {
                try {
                    prefix = Integer.parseInt(raw.substring(slash + 1).trim());
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("非法的 CIDR 前缀长度：" + raw, ex);
                }
                if (prefix < 0 || prefix > maxBits) {
                    throw new IllegalArgumentException(
                            "CIDR 前缀长度越界（应为 0-" + maxBits + "）：" + raw);
                }
            }
            return new CidrRule(bytes, prefix);
        }

        boolean matches(InetAddress candidate) {
            byte[] target = candidate.getAddress();
            if (target.length != networkBytes.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            int remBits = prefixLength % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (target[i] != networkBytes[i]) {
                    return false;
                }
            }
            if (remBits == 0) {
                return true;
            }
            int mask = 0xFF << (8 - remBits);
            return (target[fullBytes] & mask) == (networkBytes[fullBytes] & mask);
        }
    }
}
