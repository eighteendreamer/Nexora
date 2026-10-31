package com.nexora.notification.adapter.output.sender;

import com.nexora.notification.domain.model.NotificationChannel;
import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;
import com.nexora.notification.domain.port.DeliveryResult;
import com.nexora.notification.domain.port.RenderedMessage;

/**
 * 单个渠道的「怎么把字节交给对方」（{@code 01-module-design} D101）。
 *
 * <h2>⚠️⚠️ 它是 <u>适配器内部的策略</u>，不是第二个端口</h2>
 * <p>D101 明确「{@code NotificationSender} 是<strong>一个</strong>端口，不是三个」——
 * 编排层（重试、限流、投递日志）对三个渠道完全一样，三个<strong>端口</strong>会让那段编排复制三遍。
 *
 * <p>本接口与 {@code domain/port/NotificationSender} 的<strong>区别</strong>在于：
 * <ul>
 *   <li>它在 {@code adapter/output/sender} 包内，<strong>package-private</strong> ——
 *       领域层与应用层都看不到它（{@code 01} §1.2 的包布局：它是「端口实现」的内部拆分）；</li>
 *   <li>它有 {@link #channel()}，让 {@link NotificationSenderAdapter} 能按渠道组装一张表 ——
 *       而<strong>端口本身没有</strong>这个方法（端口不该知道「谁实现了我」）。</li>
 * </ul>
 *
 * <p>⚠️ <strong>实现必须遵守端口的契约：失败用返回值表达，不让异常穿出</strong>
 * （{@code MEMORY.md} 4.17）。异常穿出会让编排层为「异常」与「失败结果」写两条路径，
 * 而它们的处置完全一样（记一次尝试 + 按上限决定去向）→ 两条路径会漂移。
 */
interface ChannelTransport {

    /**
     * 本实现负责的渠道。
     *
     * @return 渠道
     */
    NotificationChannel channel();

    /**
     * 发送一条已渲染的消息。
     *
     * @param message 已渲染的消息
     * @param config  该渠道 Provider 的配置（凭据只在实现内部解析）
     * @param secret  凭据<strong>密文</strong>（未配置时为 {@link ProviderSecret#none()}）
     * @return 投递结果（<strong>不抛异常</strong>）
     */
    DeliveryResult send(RenderedMessage message, ProviderConfig config, ProviderSecret secret);

    /**
     * 不带凭据的发送（{@code secret = none()}）。
     *
     * @param message 已渲染的消息
     * @param config  配置
     * @return 投递结果
     */
    default DeliveryResult send(RenderedMessage message, ProviderConfig config) {
        return send(message, config, ProviderSecret.none());
    }
}
