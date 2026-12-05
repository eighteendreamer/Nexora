package com.nexora.server.adapter.output.transport.ssh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.nexora.core.common.net.HostResolver;
import com.nexora.server.adapter.output.transport.ConnectionProbeResult;
import com.nexora.server.adapter.output.transport.ServerConnectionSpec;
import com.nexora.server.domain.model.HostAddress;
import com.nexora.server.domain.model.SshPort;
import com.nexora.server.domain.model.SshUser;
import com.nexora.server.domain.repository.ServerCredentialRepository;
import com.nexora.server.domain.repository.ServerSecretPort;
import com.nexora.server.infrastructure.ServerOutboundProperties;
import java.io.IOException;
import java.net.InetAddress;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * SEC-01 回归守卫：服务器 SSH 出站策略默认拒绝私网 / 回环 / 云元数据段，支持白名单显式放行。
 */
class ServerOutboundPolicyTest {

    private static HostResolver fixedResolver(Map<String, List<String>> table) {
        return host -> {
            List<String> ips = table.getOrDefault(host, List.of(host));
            List<InetAddress> result = new java.util.ArrayList<>(ips.size());
            for (String ip : ips) {
                result.add(InetAddress.getByName(ip));
            }
            return result;
        };
    }

    @ParameterizedTest
    @DisplayName("默认策略拒绝回环、私网与云元数据地址")
    @ValueSource(strings = {
        "127.0.0.1", "127.0.0.2", "169.254.169.254",
        "10.0.0.1", "172.16.0.1", "192.168.1.1",
        "[::1]", "[fc00::1]", "[fe80::1]"
    })
    void 默认拒绝内网与元数据地址(String host) {
        ServerOutboundPolicy policy = new ServerOutboundPolicy(
                fixedResolver(Map.of()), new ServerOutboundProperties());

        assertThatThrownBy(() -> policy.resolveAndValidate(new HostAddress(host)))
                .isInstanceOf(ServerOutboundPolicy.OutboundBlockedException.class);
    }

    @Test
    @DisplayName("域名解析含多条记录时只要有一条命中私网即整体拒绝（防混合 A 记录绕过）")
    void 域名混合公私网记录整体拒绝() {
        HostResolver resolver = fixedResolver(
                Map.of("dual.example.com", List.of("93.184.216.34", "169.254.169.254")));
        ServerOutboundPolicy policy = new ServerOutboundPolicy(
                resolver, new ServerOutboundProperties());

        assertThatThrownBy(() -> policy.resolveAndValidate(new HostAddress("dual.example.com")))
                .isInstanceOf(ServerOutboundPolicy.OutboundBlockedException.class);
    }

    @Test
    @DisplayName("公网地址放行并返回解析后的 IP 字面量（防 DNS 重绑定）")
    void 公网地址放行并返回解析IP() throws IOException {
        HostResolver resolver = fixedResolver(Map.of("prod.example.com", List.of("93.184.216.34")));
        ServerOutboundPolicy policy = new ServerOutboundPolicy(
                resolver, new ServerOutboundProperties());

        String validated = policy.resolveAndValidate(new HostAddress("prod.example.com"));

        assertThat(validated).isEqualTo("93.184.216.34");
    }

    @Test
    @DisplayName("运维显式配置 allowed-cidrs 时仅放行匹配网段，其余私网仍被拒绝")
    void 白名单仅放行指定网段() throws IOException {
        ServerOutboundProperties props = new ServerOutboundProperties();
        props.setAllowedCidrs(List.of("127.0.0.1/32", "10.10.0.0/16"));
        ServerOutboundPolicy policy = new ServerOutboundPolicy(fixedResolver(Map.of()), props);

        assertThat(policy.resolveAndValidate(new HostAddress("127.0.0.1"))).isEqualTo("127.0.0.1");
        assertThat(policy.resolveAndValidate(new HostAddress("10.10.1.5"))).isEqualTo("10.10.1.5");
        assertThatThrownBy(() -> policy.resolveAndValidate(new HostAddress("169.254.169.254")))
                .isInstanceOf(ServerOutboundPolicy.OutboundBlockedException.class);
        assertThatThrownBy(() -> policy.resolveAndValidate(new HostAddress("10.20.0.1")))
                .isInstanceOf(ServerOutboundPolicy.OutboundBlockedException.class);
    }

    @Test
    @DisplayName("SshTransport.probe 对被拒目标在发包前直接返回 OTHER，不触发真实网络连接")
    void 探测被拒地址统一返回other且不发连接() {
        ServerOutboundPolicy policy = new ServerOutboundPolicy(
                fixedResolver(Map.of()), new ServerOutboundProperties());
        // client 未启动（为 null）——若代码越过了策略去调 client.connect 会直接 NPE
        SshTransport transport = new SshTransport(
                mock(ServerSecretPort.class), mock(ServerCredentialRepository.class), policy);

        ServerConnectionSpec spec = new ServerConnectionSpec(
                1L, new HostAddress("169.254.169.254"), new SshPort(80), new SshUser("root"),
                1L, Duration.ofSeconds(5), ServerConnectionSpec.KnownHostsPolicy.ACCEPT_NEW, null);

        ConnectionProbeResult result = transport.probe(spec);

        assertThat(result.success()).isFalse();
        assertThat(result.reason()).isEqualTo(ConnectionProbeResult.FailureReason.OTHER);
    }
}
