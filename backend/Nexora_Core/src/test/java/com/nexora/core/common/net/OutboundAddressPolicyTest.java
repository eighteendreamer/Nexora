package com.nexora.core.common.net;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * {@link OutboundAddressPolicy} 的边界用例（原 M20 的 {@code WebhookOutboundTest}「地址策略」嵌套类）。
 *
 * <p>⚠️⚠️ <strong>本类用例是「规则的家」的用例</strong> —— M20 的 Webhook 出站与
 * M12 的探测都委托到这里，因此<strong>这里红了就是两处都红</strong>。
 *
 * <h2>⚠️ 为什么它必须是<u>纯函数</u>测法（不碰网络）</h2>
 * <p>用真实网络测它既慢又不稳，而且<strong>测不出「检查发生在哪一层」</strong>
 * （{@code MEMORY.md} 2.7 第 ③ 条）。本类<strong>一个网络调用都没有</strong>。
 *
 * <p>⚠️ 「经 transport 注入桩 resolver」的那几条用例**留在 M20** ——
 * 它们测的是「transport 有没有真的调用本策略」，不是策略本身。
 */
class OutboundAddressPolicyTest {

    @Nested
    @DisplayName("必须被拒的地址段")
    class 被拒段 {

        @Test
        @DisplayName("⚠️⚠️ 内网 / 回环 / 链路本地 / ULA / 保留段全部被拒")
        void 危险段全部被拒() throws Exception {
            for (String ip :
                    List.of(
                            // 内网
                            "10.0.0.1",
                            "172.16.0.1",
                            "192.168.1.1",
                            // 回环
                            "127.0.0.1",
                            "127.255.255.254",
                            // 链路本地 —— 云元数据端点
                            "169.254.169.254",
                            // IPv6 回环与 ULA
                            "::1",
                            "fc00::1",
                            "fd12:3456::1",
                            // 未指定 / 组播 / 广播 / 保留
                            "0.0.0.0",
                            "224.0.0.1",
                            "255.255.255.255",
                            "240.0.0.1",
                            // CGNAT 与保留段
                            "100.64.0.1",
                            "192.0.0.1",
                            "198.18.0.1")) {
                assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName(ip)))
                        .as("%s 必须被拒", ip)
                        .isTrue();
            }
        }

        @Test
        @DisplayName("⚠️⚠️ IPv4-mapped 是一条绕过路径：::ffff:127.0.0.1 必须被拒")
        void IPv4映射地址被拒() throws Exception {
            // ⚠️ 只判「是不是 IPv6」会放过它 —— 必须取出内嵌的 IPv4 再判
            for (String ip :
                    List.of("::ffff:127.0.0.1", "::ffff:10.0.0.1", "::ffff:169.254.169.254")) {
                assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName(ip)))
                        .as("%s 必须被拒", ip)
                        .isTrue();
            }
        }
    }

    @Nested
    @DisplayName("必须放行的地址")
    class 放行 {

        @Test
        @DisplayName("⚠️ 公网地址必须<u>放行</u>（不能把合法地址也拦了）")
        void 公网放行() throws Exception {
            for (String ip : List.of("93.184.216.34", "8.8.8.8", "1.1.1.1", "2606:2800::1")) {
                assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName(ip)))
                        .as("%s 不该被拒", ip)
                        .isFalse();
            }
        }

        @Test
        @DisplayName("⚠️ 内网段的两端也要判对（边界值不是「差不多」）")
        void 内网段边界() throws Exception {
            // 10.0.0.0/8 的两端
            assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName("10.0.0.0"))).isTrue();
            assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName("10.255.255.255")))
                    .isTrue();
            // ⚠️ 11.0.0.0 已经出了 10/8 → 放行
            assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName("11.0.0.0"))).isFalse();
            // 100.64.0.0/10 的两端（CGNAT）
            assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName("100.64.0.0")))
                    .isTrue();
            assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName("100.127.255.255")))
                    .isTrue();
            // ⚠️ 100.128.0.0 已出 CGNAT → 放行
            assertThat(OutboundAddressPolicy.isBlocked(InetAddress.getByName("100.128.0.0")))
                    .isFalse();
        }
    }
}
