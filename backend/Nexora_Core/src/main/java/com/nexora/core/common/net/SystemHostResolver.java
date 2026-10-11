package com.nexora.core.common.net;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 生产环境的域名解析实现（{@link HostResolver} 的默认实现）。
 *
 * <p>⚠️ 与 {@link HostResolver} 一起上提到 Core（{@code ROADMAP.md} §5.5 的 TD-12）——
 * 它只有一行，但<strong>两份「一行」也是两份</strong>，而第二份可能悄悄改成
 * 「解析后缓存」（那会让 {@link OutboundAddressPolicy} 的校验与真正连的 IP 不一致）。
 *
 * <p>⚠️ <strong>不加 {@code @Component("...")} 消歧</strong>：全平台只有这一个实现。
 * 将来若引入第二个（如带缓存的），按平台约定<strong>由后加入的那个改名</strong>
 * （{@code MEMORY.md} 2.21 第 ③ 条）。
 */
@Component
public class SystemHostResolver implements HostResolver {

    @Override
    public List<InetAddress> resolve(String host) throws UnknownHostException {
        return Arrays.asList(InetAddress.getAllByName(host));
    }
}
