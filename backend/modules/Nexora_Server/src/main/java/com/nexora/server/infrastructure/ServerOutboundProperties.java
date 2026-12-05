package com.nexora.server.infrastructure;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 服务器 SSH 出站地址策略配置（SEC-01）。
 *
 * <p>默认拒绝回环、私网与云元数据地址段（{@code OutboundAddressPolicy}），防止受限 SSRF
 * 与内网端口探测；当部署确实需要管理内网或本机服务器时，由运维通过 {@code allowed-cidrs}
 * 显式放行指定网段（或将 {@code block-private-addresses} 设为 {@code false}）。
 */
@ConfigurationProperties(prefix = "nexora.server.outbound")
public class ServerOutboundProperties {

    /** 默认开启私网 / 回环 / 元数据段拦截（收紧为默认，放宽需显式配置）。 */
    private boolean blockPrivateAddresses = true;

    /**
     * 显式放行的 CIDR 白名单（如 {@code 10.0.0.0/8}、{@code 127.0.0.1/32}、{@code ::1/128}）。
     * 裸 IP 字面量按主机位（IPv4 {@code /32}、IPv6 {@code /128}）处理。
     */
    private List<String> allowedCidrs = List.of();

    public boolean isBlockPrivateAddresses() {
        return blockPrivateAddresses;
    }

    public void setBlockPrivateAddresses(boolean blockPrivateAddresses) {
        this.blockPrivateAddresses = blockPrivateAddresses;
    }

    public List<String> getAllowedCidrs() {
        return allowedCidrs;
    }

    public void setAllowedCidrs(List<String> allowedCidrs) {
        this.allowedCidrs = allowedCidrs == null ? List.of() : List.copyOf(allowedCidrs);
    }
}
