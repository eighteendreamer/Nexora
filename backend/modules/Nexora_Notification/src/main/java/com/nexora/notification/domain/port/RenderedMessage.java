package com.nexora.notification.domain.port;

import com.nexora.notification.domain.model.NotificationChannel;
import java.util.Objects;

/**
 * 一条<strong>已渲染</strong>的消息（{@code 01-module-design} D101 的端口入参）。
 *
 * <h2>⚠️ 正文已经是<u>渲染后</u>的文本</h2>
 * <p>适配器<strong>不做</strong>变量替换 —— 那是 {@code TemplateRenderer} 的职责
 * （{@code 01} D104）。若让适配器也能替换，「渲染规则」就有了第二份实现。
 *
 * <h2>⚠️ {@code recipient} 是「这个人」的地址，不是「投递目标」</h2>
 * <table border="1">
 *   <caption>各渠道的取值</caption>
 *   <tr><th>渠道</th><th>{@code recipient}</th><th>从哪来</th></tr>
 *   <tr><td>{@code EMAIL}</td><td>邮箱地址</td><td>投递那一刻从 IAM 取（{@code 02} §2.2）</td></tr>
 *   <tr><td>{@code SMS}</td><td>手机号</td><td>同上</td></tr>
 *   <tr><td>{@code WEBHOOK}</td><td>⚠️ <strong>{@code null}</strong></td>
 *       <td>目标 URL 是 <strong>Provider 的配置</strong>（租户级），不是「这个人」的属性</td></tr>
 *   <tr><td>{@code IN_APP}</td><td>⚠️ <strong>{@code null}</strong></td>
 *       <td>它<strong>不经过</strong>本端口（{@code NotificationChannel#requiresProvider()}）</td></tr>
 * </table>
 *
 * <h2>⚠️ 载荷里<u>不含</u> {@code recipientUserId}</h2>
 * <p>适配器不需要它 —— 它需要的只有「往哪发」与「发什么」。
 * ⚠️ 少给一个字段就少一个<strong>可能被写进日志的 PII</strong>
 * （{@code 02} §2.2：本模块不做 PII 的第二份存储）。
 *
 * @param channel   渠道（<strong>不得为 {@code IN_APP}</strong>）
 * @param recipient 收件地址，见上表（{@code WEBHOOK} 时为 {@code null}）
 * @param title     渲染后的标题
 * @param body      渲染后的正文
 */
public record RenderedMessage(NotificationChannel channel, String recipient, String title, String body) {

    /**
     * 构造并校验。
     *
     * @param channel   渠道
     * @param recipient 收件地址，可为 {@code null}（见上表）
     * @param title     渲染后的标题
     * @param body      渲染后的正文
     * @throws NullPointerException     渠道 / 标题 / 正文为 {@code null}
     * @throws IllegalArgumentException 渠道为 {@code IN_APP}，或需要地址的渠道没给地址
     */
    public RenderedMessage {
        Objects.requireNonNull(channel, "渠道不可为空");
        Objects.requireNonNull(title, "标题不可为空");
        Objects.requireNonNull(body, "正文不可为空");
        if (!channel.requiresProvider()) {
            // ⚠️ IN_APP 不该走到端口 —— 它读写本模块自己的库
            throw new IllegalArgumentException(channel + " 不经过投递端口");
        }
        if (channel == NotificationChannel.WEBHOOK) {
            if (recipient != null) {
                // ⚠️ Webhook 的目标由 Provider 配置决定；这里给值说明调用方搞错了「目标是谁」
                throw new IllegalArgumentException("Webhook 的 recipient 必须为 null（目标在 Provider 配置里）");
            }
        } else if (recipient == null || recipient.isBlank()) {
            // ⚠️ EMAIL / SMS 没有地址 = 投不出去，且这个错误**不该等到 SMTP 才暴露**
            throw new IllegalArgumentException(channel + " 必须有收件地址");
        }
    }
}
