package com.nexora.notification.adapter.output.sender;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.NotificationSender;
import com.nexora.notification.domain.port.RenderedMessage;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@link NotificationSender} 端口的<strong>唯一</strong>实现
 * （{@code 01-module-design} D101：一个端口，不是三个）。
 *
 * <h2>⚠️⚠️ 它只做一件事：按 {@code message.channel()} 选一个 {@link ChannelTransport}</h2>
 * <p>「差异只在『怎么把字节交给对方』，那正是适配器内部的事」——
 * 因此编排层看到的是<strong>一个</strong>端口、<strong>一种</strong>结果形状，
 * 而三个渠道的差异被收敛在这张表里。
 *
 * <h2>⚠️ 重复的渠道在启动时就失败</h2>
 * <p>两个 {@code ChannelTransport} 声明同一个渠道时，Spring 会注入两条 ——
 * 而「后注册的覆盖先注册的」会让<strong>哪个实现在生效</strong>取决于 bean 顺序
 * （一个<strong>不报错</strong>的随机行为）。因此在构造器里直接抛。
 * ⚠️ 这与「跨模块同名 {@code @Component} 争 bean 名」是同一族问题
 * （{@code MEMORY.md} 2.21 第 ③ 条）—— 只不过那一条在 Spring 层面就炸了，这一条不会。
 */
@Component
class NotificationSenderAdapter implements NotificationSender {

    private final Map<NotificationChannel, ChannelTransport> transports;

    /**
     * 构造。
     *
     * @param transports 全部渠道实现（Spring 注入）
     * @throws IllegalStateException 同一渠道被实现两次
     */
    NotificationSenderAdapter(List<ChannelTransport> transports) {
        Map<NotificationChannel, ChannelTransport> table =
                new EnumMap<>(NotificationChannel.class);
        for (ChannelTransport transport : transports) {
            ChannelTransport previous = table.put(transport.channel(), transport);
            if (previous != null) {
                throw new IllegalStateException(
                        "渠道 " + transport.channel() + " 有两个发送实现："
                                + previous.getClass().getName() + " 与 "
                                + transport.getClass().getName());
            }
        }
        this.transports = Map.copyOf(table);
    }

    @Override
    public DeliveryResult send(
            RenderedMessage message, ProviderConfig config, ProviderSecret secret) {
        ChannelTransport transport = transports.get(message.channel());
        if (transport == null) {
            // ⚠️ IN_APP 走不到这里（RenderedMessage 的构造器直接拒它）——
            //    这一支是**防御性**的：将来加渠道时忘了实现，会得到「环境未就绪」
            //    而不是一个 NPE（那会被报成 500）
            return DeliveryResult.unavailable(
                    "渠道 " + message.channel() + " 没有可用的发送实现");
        }
        return transport.send(message, config, secret);
    }
}
