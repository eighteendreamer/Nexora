package com.nexora.notification.domain.port;

import com.nexora.notification.domain.model.ProviderConfig;
import com.nexora.notification.domain.model.ProviderSecret;

/**
 * 投递端口（{@code 01-module-design} D101）。
 *
 * <h2>⚠️⚠️ 它只有<u>一个</u>方法，覆盖<u>三个</u>渠道</h2>
 * <p>渠道由 {@link RenderedMessage#channel()} 决定，实现在同一个 {@code sender} 包下
 * <strong>按渠道分文件</strong>。
 *
 * <p>⚠️ <strong>为什么不拆成 {@code EmailSender} / {@code SmsSender} / {@code WebhookSender}</strong>：
 * 编排层（重试、投递日志、<strong>先标 {@code SENDING} 再发</strong>）对三个渠道
 * <strong>完全一样</strong> —— 三个端口会让那段编排<strong>复制三遍</strong>
 * （{@code MEMORY.md} 1.12）。
 * <strong>差异只在「怎么把字节交给对方」，那正是适配器内部的事。</strong>
 *
 * <h2>⚠️ 端口<u>不抛异常</u>表达失败</h2>
 * <p>见 {@link DeliveryResult}：连不上 / 超时 / DNS 失败都要转成
 * {@code success = false} 的结果。
 *
 * <h2>⚠️ 本端口是<u>同步阻塞</u>的</h2>
 * <p>调用方是<strong>定时任务</strong>（{@code 01} D102/D108），不是请求线程 ——
 * 因此同步阻塞是可接受的，且它让「超时」有一个<strong>单一</strong>的落点
 * （适配器的 HTTP / SMTP 超时），而不是散在异步编排里。
 *
 * <h2>⚠️ 凭据的读取<u>只</u>在实现里发生</h2>
 * <p>{@link ProviderConfig} <strong>不含</strong>凭据（{@code 02} §四 第 4 条）——
 * 它只有 {@code credentialRef}（密钥管理里的键名）。
 * 实现据此去取真正的凭据，且<strong>绝不</strong>把它写进日志、审计或异常消息。
 */
public interface NotificationSender {

    /**
     * 投递一条消息。
     *
     * <p>⚠️ <strong>实现必须自行处理超时</strong>（{@code 01} D105 第 3 道闸）——
     * 端口<strong>不</strong>提供超时参数：让调用方传超时会把「多久算太久」变成
     * 一个<strong>每个调用点都能不同</strong>的值，而它其实是适配器的属性
     * （SMTP 与 HTTP 的合理超时不同）。
     *
     * <p>⚠️ Webhook 的实现还必须：<strong>解析后校验 IP</strong>（私网/回环/链路本地一律拒）、
     * <strong>不跟随重定向</strong>、<strong>限制响应体大小</strong>（{@code 01} D105）。
     *
     * @param message 已渲染的消息
     * @param config  Provider 配置（<strong>不含凭据</strong>，只有 {@code credentialRef}）
     * @return 投递结果（<strong>不抛异常表达失败</strong>）
     */
    /**
     * 投递一条消息（<strong>带凭据密文 —— 生产路径走这个</strong>）。
     *
     * <p>⚠️⚠️ 凭据以<strong>密文</strong>传入（{@link ProviderSecret}），解密
     * <strong>只在</strong>实现内部发生：端口这层不该出现明文，否则编排层的日志 /
     * 异常链都可能把它带出去。
     *
     * <p>⚠️ 漏传凭据的后果不是「报错」，而是<strong>匿名裸连</strong> ——
     * 对 SMTP 中继通常表现为「被拒」，更糟的是「被当成内部中继放行」，
     * 于是「配了认证」与「没配」在结果上看起来一样。
     *
     * @param message 已渲染的消息
     * @param config  Provider 配置（<strong>不含凭据</strong>）
     * @param secret  凭据密文（未配置时传 {@link ProviderSecret#none()}）
     * @return 投递结果（<strong>不抛异常表达失败</strong>）
     */
    DeliveryResult send(RenderedMessage message, ProviderConfig config, ProviderSecret secret);

    /**
     * 不带凭据的投递（{@code secret = none()}）。
     *
     * <p>⚠️ 只为「确实不需要凭据」的调用点与既有测试保留 ——
     * <strong>生产投递路径必须用三参版本</strong>。
     *
     * @param message 已渲染的消息
     * @param config  Provider 配置
     * @return 投递结果
     */
    default DeliveryResult send(RenderedMessage message, ProviderConfig config) {
        return send(message, config, ProviderSecret.none());
    }
}
