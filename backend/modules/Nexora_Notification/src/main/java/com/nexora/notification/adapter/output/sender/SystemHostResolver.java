package com.nexora.notification.adapter.output.sender;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 生产环境的解析实现（{@link HostResolver} 的默认实现）。
 *
 * <p>⚠️ <strong>不加 {@code @Component("...")} 消歧</strong>：本模块目前只有这一个实现。
 * 将来若引入第二个（如带缓存的），按平台约定<strong>由后加入的那个改名</strong>
 * （{@code MEMORY.md} 2.21 第 ③ 条）。
 */
@Component
class SystemHostResolver implements HostResolver {

    @Override
    public List<InetAddress> resolve(String host) throws UnknownHostException {
        return Arrays.asList(InetAddress.getAllByName(host));
    }
}
